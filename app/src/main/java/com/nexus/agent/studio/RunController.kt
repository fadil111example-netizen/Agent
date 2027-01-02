package com.nexus.agent.studio

import com.nexus.agent.Graph
import com.nexus.agent.linux.LinuxManager
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

enum class RunPhase { IDLE, BUILDING, INSTALLING, LAUNCHED, FAILED }

data class RunState(
    val project: String = "",
    val phase: RunPhase = RunPhase.IDLE,
    val message: String = "",
    val packageName: String = "",
    val requestedAt: Long = 0,
    val taskId: Long = 0,
) {
    val active get() = phase == RunPhase.BUILDING || phase == RunPhase.INSTALLING
}

/** Run = build varian → pasang → buka aplikasi. */
object RunController {
    val state = MutableStateFlow(RunState())

    fun run(project: File, action: String, jdk: Int) {
        if (state.value.phase == RunPhase.BUILDING) return
        val path = project.absolutePath
        // Token membedakan callback run ini dari run lama yang sudah dibatalkan.
        val token = System.nanoTime()
        state.value = RunState(path, RunPhase.BUILDING, "Membangun ${project.name}…", requestedAt = token)
        val id = Builder.start(project, action, jdk) { result ->
            val current = state.value
            if (current.requestedAt != token || current.phase != RunPhase.BUILDING) return@start
            state.value = when {
                result == null -> current.copy(phase = RunPhase.IDLE, message = "Dibatalkan")
                !result.success -> current.copy(phase = RunPhase.FAILED, message = "Build gagal")
                result.apks.isEmpty() -> current.copy(phase = RunPhase.IDLE, message = "Build sukses (tanpa APK)")
                else -> install(current, File(pick(result.apks)))
            }
        }
        if (state.value.phase == RunPhase.BUILDING) state.value = state.value.copy(taskId = id)
    }

    /** APK universal/arm64 lebih dulu bila build menghasilkan beberapa (ABI split). */
    fun pick(apks: List<String>): String =
        apks.firstOrNull { "universal" in it.substringAfterLast('/') }
            ?: apks.firstOrNull { "arm64" in it.substringAfterLast('/') }
            ?: apks.first()

    private fun install(current: RunState, apk: File): RunState {
        val pkg = AppLauncher.packageOf(apk).orEmpty()
        val requestedAt = System.currentTimeMillis()
        val problem = Builder.installApk(apk)
        return if (problem != null) current.copy(phase = RunPhase.FAILED, message = problem)
        else current.copy(
            phase = RunPhase.INSTALLING, message = "Menunggu konfirmasi pemasangan…",
            packageName = pkg, requestedAt = requestedAt,
        )
    }

    /** Dipanggil saat Studio kembali aktif: bila paket sudah terpasang, buka aplikasinya. */
    fun onResume() {
        val current = state.value
        if (current.phase != RunPhase.INSTALLING || current.packageName.isEmpty()) return
        val pm = Graph.app.packageManager
        val updated = runCatching { pm.getPackageInfo(current.packageName, 0).lastUpdateTime }.getOrNull() ?: return
        if (updated < current.requestedAt - 2000) return
        val intent = pm.getLaunchIntentForPackage(current.packageName)
        state.value = if (intent == null) {
            current.copy(phase = RunPhase.LAUNCHED, message = "Terpasang (tidak punya layar utama)")
        } else {
            runCatching { Graph.app.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .fold(
                    { current.copy(phase = RunPhase.LAUNCHED, message = "Aplikasi dibuka") },
                    { current.copy(phase = RunPhase.FAILED, message = "Tidak bisa membuka: ${it.message}") },
                )
        }
    }

    /** Stop: batalkan build yang berjalan/antre, atau batalkan peluncuran yang menunggu. */
    fun stop() {
        val current = state.value
        if (current.phase == RunPhase.BUILDING) {
            val task = TaskQueue.tasks.value.firstOrNull { it.id == current.taskId }
            if (task != null) TaskQueue.cancel(current.taskId) else LinuxManager.cancel()
        }
        state.value = current.copy(phase = RunPhase.IDLE, message = "Dihentikan")
    }
}
