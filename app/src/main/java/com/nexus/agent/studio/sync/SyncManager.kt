package com.nexus.agent.studio.sync

import android.content.Context
import android.net.ConnectivityManager
import com.nexus.agent.Graph
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.TaskQueue
import com.nexus.agent.studio.core.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import java.security.MessageDigest

enum class SyncStatus { IDLE, QUEUED, RUNNING, SUCCESS, FAILED, CANCELLED }

data class SyncState(
    val status: SyncStatus = SyncStatus.IDLE,
    val progress: SyncProgress = SyncProgress(),
    val startedAt: Long = 0,
    val endedAt: Long = 0,
    val log: List<String> = emptyList(),
    val diagnosis: Diagnosis? = null,
    val model: ProjectModel? = null,
    /** Berkas Gradle berubah sejak model terakhir (atau belum pernah sync). */
    val stale: Boolean = false,
    val offline: Boolean = false,
) {
    val active get() = status == SyncStatus.QUEUED || status == SyncStatus.RUNNING
}

@Serializable
private data class SyncCache(val hash: String, val model: ProjectModel, val time: Long)

/** Project Sync: satu antrean, satu proses Gradle, cache per sidik jari berkas Gradle. */
object SyncManager {
    val states = MutableStateFlow<Map<String, SyncState>>(emptyMap())
    private val tasks = HashMap<String, Long>()

    fun state(root: File): SyncState = states.value[root.absolutePath] ?: SyncState()

    private fun set(path: String, block: (SyncState) -> SyncState) =
        states.update { it + (path to block(it[path] ?: SyncState())) }

    private fun cacheFile(path: String): File {
        val key = MessageDigest.getInstance("SHA-256").digest(path.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        return File(Graph.app.filesDir, "studio/sync/$key.json")
    }

    private fun readCache(path: String): SyncCache? =
        runCatching { ModelParser.json.decodeFromString(SyncCache.serializer(), cacheFile(path).readText()) }.getOrNull()

    /** Dipanggil saat proyek dibuka (thread IO): muat cache, lalu sync otomatis bila perlu. */
    fun open(root: File, jdk: Int, auto: Boolean) {
        if (!GradleFiles.isGradleProject(root) || state(root).active) return
        val hash = runCatching { GradleFiles.hash(root) }.getOrNull() ?: return
        val cache = readCache(root.absolutePath)
        val fresh = cache?.hash == hash
        set(root.absolutePath) { it.copy(model = cache?.model ?: it.model, stale = !fresh) }
        // Kegagalan sebelumnya tidak diulang otomatis; pengguna menekan Coba lagi.
        val last = state(root).status
        if (!fresh && auto && (last == SyncStatus.IDLE || last == SyncStatus.SUCCESS) && LinuxEnv.isInstalled()) start(root, jdk)
    }

    /** Setelah simpan / tugas selesai (thread IO): tandai bila berkas Gradle berubah. */
    fun checkStale(root: File) {
        if (!GradleFiles.isGradleProject(root) || state(root).active) return
        val hash = runCatching { GradleFiles.hash(root) }.getOrNull() ?: return
        val cache = readCache(root.absolutePath)
        set(root.absolutePath) { it.copy(stale = cache?.hash != hash) }
    }

    private fun online(): Boolean = runCatching {
        (Graph.app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetwork != null
    }.getOrDefault(true)

    fun start(root: File, jdk: Int) {
        val path = root.absolutePath
        synchronized(this) {
            if (state(root).active) return
            set(path) {
                SyncState(status = SyncStatus.QUEUED, startedAt = System.currentTimeMillis(), model = it.model, stale = it.stale)
            }
        }
        var success = false
        var id = 0L
        id = TaskQueue.enqueue(
            "Sync ${root.name}",
            onDone = {
                val current = synchronized(this) { tasks[path] == id }
                set(path) { s ->
                    if (!current || !s.active) s
                    else if (success) s.copy(status = SyncStatus.SUCCESS, endedAt = System.currentTimeMillis())
                    else if (s.diagnosis != null) s.copy(status = SyncStatus.FAILED, endedAt = System.currentTimeMillis())
                    else s.copy(status = SyncStatus.CANCELLED, endedAt = System.currentTimeMillis())
                }
            },
        ) { sink ->
            set(path) { it.copy(status = SyncStatus.RUNNING, startedAt = System.currentTimeMillis()) }
            val log = ArrayList<String>()
            fun line(raw: String) {
                val l = raw.take(600)
                if (SyncProgressParser.visible(l)) {
                    log.add(l)
                    if (log.size > 900) log.removeAt(0)
                    sink.line(l)
                }
                set(path) { s -> s.copy(progress = SyncProgressParser.apply(s.progress, l), log = log.toList()) }
            }
            if (!LinuxEnv.isInstalled()) {
                line("GAGAL: Linux belum terpasang. Buka Studio → Toolchain.")
                set(path) { it.copy(diagnosis = SyncDiagnoser.diagnose(log)) }
                return@enqueue false
            }
            val hadWrapper = File(root, "gradle/wrapper/gradle-wrapper.properties").isFile
            val hash = GradleFiles.hash(root)
            val cache = readCache(path)
            val offline = !online() || cache?.hash == hash
            var rc = Builder.locked { execSync(root, if (offline) "sync-offline" else "sync", jdk, ::line) }
            set(path) { it.copy(offline = offline) }
            if (rc != 0 && offline && online()) {
                line("▶ Cache offline belum lengkap, mengulang dengan internet")
                set(path) { it.copy(offline = false) }
                log.clear()
                rc = Builder.locked { execSync(root, "sync", jdk, ::line) }
            }
            val model = if (rc == 0) {
                ModelParser.parse(
                    File(root, ".nexus-out/sync").listFiles().orEmpty().filter { it.extension == "json" }.map { it.readText() },
                )
            } else null
            if (model == null) {
                set(path) { it.copy(diagnosis = SyncDiagnoser.diagnose(log)) }
                false
            } else {
                val finalHash = if (hadWrapper) hash else GradleFiles.hash(root)
                val data = SyncCache(finalHash, model, System.currentTimeMillis())
                runCatching { Paths.atomicWrite(cacheFile(path), ModelParser.json.encodeToString(SyncCache.serializer(), data).toByteArray()) }
                val stale = GradleFiles.hash(root) != finalHash
                set(path) { it.copy(model = model, stale = stale, diagnosis = null) }
                success = true
                true
            }
        }
        synchronized(this) { tasks[path] = id }
    }

    private fun execSync(root: File, action: String, jdk: Int, onLine: (String) -> Unit): Int {
        val path = LinuxEnv.canonical(root.absolutePath)
        val scripts = Builder.installScripts()
        return LinuxEnv.exec(
            "bash $scripts/nx-build.sh ${Builder.quote(path)} $action $jdk",
            cwd = path,
            binds = LinuxEnv.bindsFor(path),
            onLine = onLine,
        )
    }

    fun cancel(root: File) {
        val path = root.absolutePath
        val id = synchronized(this) { tasks[path] } ?: return
        val running = TaskQueue.tasks.value.firstOrNull { it.id == id }
        if (running != null) TaskQueue.cancel(id) else LinuxManager.cancel()
        set(path) { if (it.active) it.copy(status = SyncStatus.CANCELLED, endedAt = System.currentTimeMillis()) else it }
    }

    /** Perbaikan "ubah versi Gradle": tulis wrapper lalu sync ulang. */
    fun setGradleVersion(root: File, version: String, jdk: Int) {
        Graph.scope.launch(Dispatchers.IO) {
            val file = File(root, "gradle/wrapper/gradle-wrapper.properties")
            val old = if (file.isFile) file.readText()
            else "distributionUrl=https\\://services.gradle.org/distributions/gradle-$version-bin.zip\n"
            file.parentFile?.mkdirs()
            file.writeText(GradleFiles.withGradleVersion(old, version))
            start(root, jdk)
        }
    }
}
