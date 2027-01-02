package com.nexus.agent.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nexus.agent.Graph
import com.nexus.agent.linux.LinuxEnv
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import kotlinx.coroutines.flow.MutableStateFlow

/** Sesi terminal hidup sepanjang proses aplikasi, jadi tetap berjalan saat layar Terminal ditutup. */
object TerminalSessions : TerminalSessionClient {
    val sessions = mutableStateListOf<TerminalSession>()
    var current by mutableIntStateOf(0)
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)
    val count = MutableStateFlow(0)

    /** Diisi layar Terminal selama tampil. */
    var view: TerminalView? = null
    /** Dipanggil saat sesi terakhir ditutup, agar layar Terminal ikut keluar. */
    var onEmpty: (() -> Unit)? = null
    private val started = HashMap<TerminalSession, Long>()

    /** [command] dijalankan lebih dulu (interaktif: input() dsb. bisa dijawab), lalu shell tetap terbuka. */
    fun create(binds: List<String>, cwd: String = "/root", command: String? = null) {
        LinuxEnv.prepareRuntime()
        val shell = if (command == null) listOf("/bin/bash", "-l")
        else listOf("/bin/bash", "-l", "-c", "$command\necho; echo \"[selesai: $?]\"; exec /bin/bash -i")
        val args = LinuxEnv.prootArgs(binds, cwd, listOf("DEBIAN_FRONTEND=dialog") + shell)
        sessions.add(
            TerminalSession(args[0], Graph.app.filesDir.path, args.toTypedArray(), LinuxEnv.hostEnv(), 5000, this),
        )
        current = sessions.lastIndex
        started[sessions[current]] = SystemClock.elapsedRealtime()
        count.value = sessions.size
    }

    fun close(session: TerminalSession) {
        val i = sessions.indexOf(session)
        if (i < 0) return
        // Sebelum emulator dibuat PID masih 0; kill(0) akan mematikan aplikasi sendiri.
        if (session.emulator != null) session.finishIfRunning()
        sessions.removeAt(i)
        if (current > i || current > sessions.lastIndex) current = (current - 1).coerceAtLeast(0)
        count.value = sessions.size
        started.remove(session)
        if (sessions.isEmpty()) onEmpty?.invoke()
    }

    fun closeAll() {
        sessions.toList().forEach { close(it) }
    }

    private fun clipboard() = Graph.app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    fun paste(session: TerminalSession) {
        val text = clipboard().primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(Graph.app)
        if (!text.isNullOrEmpty()) session.emulator?.paste(text.toString())
    }

    private fun refresh(session: TerminalSession) {
        view?.let { if (it.currentSession === session) it.onScreenUpdated() }
    }

    override fun onTextChanged(changedSession: TerminalSession) = refresh(changedSession)
    override fun onTitleChanged(changedSession: TerminalSession) {}
    override fun onSessionFinished(finishedSession: TerminalSession) {
        // `exit` langsung menutup sesi. Gagal saat baru dibuka dibiarkan tampil agar pesannya terbaca.
        val age = SystemClock.elapsedRealtime() - (started[finishedSession] ?: 0L)
        if (finishedSession.exitStatus == 0 || age > 3_000) close(finishedSession) else refresh(finishedSession)
    }
    override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
        clipboard().setPrimaryClip(ClipData.newPlainText("terminal", text.orEmpty()))
    }
    override fun onPasteTextFromClipboard(session: TerminalSession?) {
        session?.let { paste(it) }
    }
    override fun onBell(session: TerminalSession) {}
    override fun onColorsChanged(session: TerminalSession) = refresh(session)
    override fun onTerminalCursorStateChange(state: Boolean) {}
    override fun setTerminalShellPid(session: TerminalSession, pid: Int) {}
    override fun getTerminalCursorStyle(): Int? = null
    override fun logError(tag: String?, message: String?) { Log.e(tag, message.orEmpty()) }
    override fun logWarn(tag: String?, message: String?) { Log.w(tag, message.orEmpty()) }
    override fun logInfo(tag: String?, message: String?) { Log.i(tag, message.orEmpty()) }
    override fun logDebug(tag: String?, message: String?) {}
    override fun logVerbose(tag: String?, message: String?) {}
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag, message, e) }
    override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag, "error", e) }
}
