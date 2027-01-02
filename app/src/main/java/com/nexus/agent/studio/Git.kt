package com.nexus.agent.studio

import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.studio.core.GitCommit
import com.nexus.agent.studio.core.GitParse
import com.nexus.agent.studio.core.GitStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.util.UUID

data class GitResult(val code: Int, val output: String) {
    val ok get() = code == 0
}

/** Git di Linux lokal. Token tidak pernah masuk ke argumen perintah, URL, atau keluaran. */
object Git {
    fun available(): Boolean = LinuxEnv.isInstalled() && File(LinuxEnv.root, "usr/bin/git").exists()

    private fun q(s: String) = Builder.quote(s)

    /** Hook, fsmonitor, dan helper kredensial dari repo tidak dijalankan (proyek impor tidak dipercaya). */
    private fun base(): String = buildString {
        val p = StudioStore.state.value.prefs
        append("git -c core.quotepath=false -c core.fileMode=false -c core.hooksPath=/dev/null ")
        append("-c core.fsmonitor=false -c core.sshCommand=ssh -c credential.helper= -c safe.directory='*' -c core.pager=cat -c core.editor=true ")
        append("-c user.name=${q(p.gitName.ifBlank { "Nexus Studio" })} -c user.email=${q(p.gitEmail.ifBlank { "studio@localhost" })} ")
    }

    private const val ASKPASS = "#!/bin/sh\n" +
        "# Token hanya diberikan ke github.com.\n" +
        "case \"\$1\" in\n" +
        "  *github.com*) case \"\$1\" in Username*) echo x-access-token ;; *) cat \"\$NX_TOKEN_FILE\" ;; esac ;;\n" +
        "  *) exit 1 ;;\n" +
        "esac\n"

    /**
     * Jalankan `git <args>` secara sinkron (panggil dari thread IO).
     * [cwd] adalah folder di HP; [auth] = sertakan token GitHub lewat GIT_ASKPASS.
     */
    fun exec(
        cwd: File,
        args: List<String>,
        auth: Boolean = false,
        timeoutSec: Long = 120,
        onLine: ((String) -> Unit)? = null,
    ): GitResult {
        if (!available()) return GitResult(127, "Git belum tersedia di Linux lokal.")
        val path = LinuxEnv.canonical(cwd.absolutePath)
        val token = if (auth) TokenVault.get() else null
        var tokenFile: File? = null
        var env = "export GIT_TERMINAL_PROMPT=0 LC_ALL=C.UTF-8; "
        try {
            if (token != null) {
                val name = ".nx-tk-" + UUID.randomUUID()
                tokenFile = File(LinuxEnv.root, "root/$name").apply {
                    parentFile?.mkdirs()
                    createNewFile()
                    setReadable(false, false)
                    setReadable(true, true)
                    writeText(token)
                }
                val ask = File(LinuxEnv.root, "root/.nx-askpass")
                ask.writeText(ASKPASS)
                ask.setExecutable(true, true)
                env += "export GIT_ASKPASS=/root/.nx-askpass NX_TOKEN_FILE=/root/$name; "
            }
            val out = StringBuilder()
            val command = env + base() + "-C " + q(path) + " " + args.joinToString(" ") { q(it) } + " 2>&1"
            val code = LinuxEnv.exec(command, binds = LinuxEnv.bindsFor(path), timeoutSec = timeoutSec) { raw ->
                val line = GitParse.redact(raw, token)
                synchronized(out) { if (out.length < 400_000) out.appendLine(line) }
                onLine?.invoke(line)
            }
            return GitResult(code, synchronized(out) { out.toString().trimEnd('\n') })
        } finally {
            tokenFile?.delete()
        }
    }

    suspend fun run(cwd: File, vararg args: String, auth: Boolean = false, timeoutSec: Long = 120): GitResult =
        runInterruptible(Dispatchers.IO) { exec(cwd, args.toList(), auth, timeoutSec) }

    fun isRepo(dir: File) = File(dir, ".git").exists()

    /** Nama cabang tanpa menjalankan git (untuk daftar proyek). */
    fun branchOf(dir: File): String? = runCatching {
        val head = File(dir, ".git/HEAD").takeIf { it.isFile }?.readText()?.trim() ?: return null
        if (head.startsWith("ref: refs/heads/")) head.removePrefix("ref: refs/heads/") else head.take(8)
    }.getOrNull()

    /** owner/repo dari remote GitHub di .git/config. */
    fun githubRepo(dir: File): Pair<String, String>? = runCatching {
        val config = File(dir, ".git/config").takeIf { it.isFile }?.readText() ?: return null
        val m = Regex("(?m)url\\s*=\\s*(?:https://(?:[^/@\\s]+@)?github\\.com/|git@github\\.com:)([\\w.-]+)/([\\w.-]+?)(?:\\.git)?/?\\s*$").find(config)
            ?: return null
        m.groupValues[1] to m.groupValues[2]
    }.getOrNull()

    suspend fun status(dir: File): Result<GitStatus> {
        val r = run(dir, "status", "--porcelain=v1", "-b", "--untracked-files=all")
        return if (r.ok) Result.success(GitParse.status(r.output)) else Result.failure(IllegalStateException(r.output))
    }

    suspend fun log(dir: File): List<GitCommit> {
        val r = run(dir, "log", "-n", "60", "--pretty=format:${GitParse.LOG_FORMAT}")
        return if (r.ok) GitParse.log(r.output) else emptyList()
    }

    suspend fun branches(dir: File): List<String> {
        val r = run(dir, "branch", "--all", "--format=%(refname:short)")
        return if (r.ok) r.output.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.endsWith("/HEAD") && it != "origin" } else emptyList()
    }

    /** Pasang git lewat antrean tugas. */
    fun install() {
        TaskQueue.enqueue("Memasang Git") { sink ->
            if (!LinuxEnv.isInstalled() && !LinuxEnv.installBase(sink)) return@enqueue false
            LinuxEnv.exec("bash ${Builder.installScripts()}/apt-repair.sh; apt-get update && apt-get install -y --no-install-recommends git ca-certificates") {
                sink.line(it.take(300))
            } == 0
        }
    }

    /** Clone lewat antrean; [onDone] menerima folder bila berhasil. */
    fun clone(url: String, branch: String, shallow: Boolean, target: File, onDone: (File?) -> Unit) {
        TaskQueue.enqueue("git clone ${target.name}", onDone = { ok -> onDone(if (ok) target else null) }) { sink ->
            if (!LinuxEnv.isInstalled() && !LinuxEnv.installBase(sink)) return@enqueue false
            if (!available()) {
                sink.line("▶ Git belum ada, memasang")
                LinuxEnv.exec("apt-get update && apt-get install -y --no-install-recommends git ca-certificates") { sink.line(it.take(300)) }
            }
            if (target.exists()) {
                sink.line("GAGAL: folder ${target.name} sudah ada")
                return@enqueue false
            }
            // Clone di penyimpanan Linux dulu: /sdcard tidak mendukung semua operasi git.
            val tmpName = "nx-clone-" + System.nanoTime()
            val tmp = File(LinuxEnv.root, "root/$tmpName")
            try {
                val args = buildList {
                    add("clone")
                    add("--progress")
                    if (shallow) {
                        add("--depth")
                        add("50")
                    }
                    if (branch.isNotBlank()) {
                        add("--branch")
                        add(branch)
                    }
                    add("--")
                    add(url)
                    add(tmpName)
                }
                val res = execInRoot(args) { line ->
                    Regex("(\\d{1,3})%").find(line)?.let { sink.pct(it.groupValues[1].toInt()) }
                    sink.line(line.take(300))
                }
                if (res != 0) return@enqueue false
                if (!tmp.renameTo(target)) {
                    sink.line("▶ Menyalin ke folder proyek")
                    check(tmp.copyRecursively(target, overwrite = false)) { "gagal menyalin hasil clone" }
                }
                true
            } finally {
                tmp.deleteRecursively()
            }
        }
    }

    /** git di /root (untuk clone), dengan token bila ada. */
    private fun execInRoot(args: List<String>, onLine: (String) -> Unit): Int {
        val token = TokenVault.get()
        var tokenFile: File? = null
        var env = "export GIT_TERMINAL_PROMPT=0; "
        try {
            if (token != null) {
                val name = ".nx-tk-" + UUID.randomUUID()
                tokenFile = File(LinuxEnv.root, "root/$name").apply {
                    createNewFile()
                    setReadable(false, false)
                    setReadable(true, true)
                    writeText(token)
                }
                File(LinuxEnv.root, "root/.nx-askpass").apply {
                    writeText(ASKPASS)
                    setExecutable(true, true)
                }
                env += "export GIT_ASKPASS=/root/.nx-askpass NX_TOKEN_FILE=/root/$name; "
            }
            return LinuxEnv.exec(env + base() + args.joinToString(" ") { q(it) } + " 2>&1", timeoutSec = 1800) {
                onLine(GitParse.redact(it, token))
            }
        } finally {
            tokenFile?.delete()
        }
    }
}
