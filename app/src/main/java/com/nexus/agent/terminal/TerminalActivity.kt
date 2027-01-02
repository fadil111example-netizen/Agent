package com.nexus.agent.terminal

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.termux.terminal.KeyHandler
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

/** Terminal interaktif (mesin tampilan dari Termux) yang masuk ke Ubuntu proot aplikasi. */
class TerminalActivity : ComponentActivity() {
    private var terminal: TerminalView? = null
    private var textSize = 0
    private val closeScreen: () -> Unit = { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        textSize = (13 * resources.displayMetrics.density).toInt()
        TerminalSessions.onEmpty = closeScreen
        if (savedInstanceState == null) openRequested(intent)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Screen() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequested(intent)
    }

    /** Permintaan dari Studio: sesi baru di folder proyek, opsional langsung menjalankan perintah. */
    private fun openRequested(intent: Intent?) {
        val cwd = intent?.getStringExtra(EXTRA_CWD) ?: return
        if (!LinuxEnv.isInstalled()) return
        val path = LinuxEnv.canonical(cwd)
        TerminalSessions.create((storageBinds() + LinuxEnv.bindsFor(path)).distinct(), path, intent.getStringExtra(EXTRA_RUN))
    }

    companion object {
        const val EXTRA_CWD = "nx.cwd"
        const val EXTRA_RUN = "nx.run"
    }

    override fun onStart() {
        super.onStart()
        terminal?.let { TerminalSessions.view = it; it.onScreenUpdated() }
    }

    override fun onDestroy() {
        if (TerminalSessions.view === terminal) TerminalSessions.view = null
        if (TerminalSessions.onEmpty === closeScreen) TerminalSessions.onEmpty = null
        super.onDestroy()
    }

    /** Terminal milik pengguna boleh melihat penyimpanan bila izinnya sudah diberikan (agen tetap dibatasi). */
    private fun storageBinds(): List<String> {
        val allowed = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else Environment.getExternalStorageDirectory().canWrite()
        return if (allowed) listOf("/storage/emulated/0", "/storage/emulated/0:/sdcard") else emptyList()
    }

    private fun showKeyboard() {
        val view = terminal ?: return
        view.requestFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(view, 0)
    }

    @Composable
    private fun Screen() {
        val rev by LinuxManager.rev.collectAsState()
        val busy by LinuxManager.busy.collectAsState()
        val installed = remember(rev) { LinuxEnv.isInstalled() }
        LaunchedEffect(installed) {
            if (installed && busy == null && TerminalSessions.sessions.isEmpty()) TerminalSessions.create(storageBinds())
        }
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            if (!installed) {
                Setup()
                return@Column
            }
            TopBar()
            val session = TerminalSessions.sessions.getOrNull(TerminalSessions.current)
            if (session == null) {
                Button(onClick = { TerminalSessions.create(storageBinds()) }, modifier = Modifier.padding(16.dp)) {
                    Text("Sesi baru")
                }
                return@Column
            }
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { ctx ->
                    TerminalView(ctx, null).also { v ->
                        v.setBackgroundColor(android.graphics.Color.BLACK)
                        v.setTextSize(textSize)
                        v.setTypeface(Typeface.MONOSPACE)
                        v.setTerminalViewClient(viewClient)
                        v.isFocusable = true
                        v.isFocusableInTouchMode = true
                        v.keepScreenOn = true
                        terminal = v
                        TerminalSessions.view = v
                        v.post { showKeyboard() }
                    }
                },
                update = { v ->
                    if (v.currentSession !== session) {
                        v.attachSession(session)
                        v.onScreenUpdated()
                    }
                },
            )
            ExtraKeys(session)
        }
    }

    @Composable
    private fun Setup() {
        val busy by LinuxManager.busy.collectAsState()
        val progress by LinuxManager.progress.collectAsState()
        val log by LinuxManager.log.collectAsState()
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Linux belum terpasang.", color = Color.White)
            Button(onClick = { LinuxManager.installBase() }, enabled = busy == null && LinuxEnv.prootReady()) {
                Text("Pasang Linux (± 300 MB)")
            }
            if (busy != null) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            Text(log.takeLast(18).joinToString("\n"), color = Color.LightGray, fontFamily = FontFamily.Monospace)
        }
    }

    @Composable
    private fun TopBar() {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TerminalSessions.sessions.forEachIndexed { i, _ ->
                TextButton(onClick = { TerminalSessions.current = i }) {
                    Text(if (i == TerminalSessions.current) "● Sesi ${i + 1}" else "Sesi ${i + 1}")
                }
            }
            TextButton(onClick = { TerminalSessions.create(storageBinds()) }) { Text("＋ Baru") }
            TextButton(onClick = {
                TerminalSessions.sessions.getOrNull(TerminalSessions.current)?.let { TerminalSessions.close(it) }
            }) { Text("✕ Tutup") }
            if (storageBinds().isEmpty() && Build.VERSION.SDK_INT >= 30) {
                TextButton(onClick = {
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")),
                    )
                }) { Text("Izin /sdcard") }
            }
        }
    }

    @Composable
    private fun ExtraKeys(session: TerminalSession) {
        fun special(code: Int) {
            val view = terminal ?: return
            if (session.emulator == null || !session.isRunning) return
            var mod = 0
            if (TerminalSessions.ctrl) mod = mod or KeyHandler.KEYMOD_CTRL
            if (TerminalSessions.alt) mod = mod or KeyHandler.KEYMOD_ALT
            view.handleKeyCode(code, mod)
            TerminalSessions.ctrl = false
            TerminalSessions.alt = false
        }
        fun char(c: Char) {
            terminal?.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_VIRTUAL_KEYBOARD, c.code, false, false)
        }
        Column(Modifier.fillMaxWidth().background(Color(0xFF151515))) {
            Row(Modifier.fillMaxWidth()) {
                Key("ESC") { special(KeyEvent.KEYCODE_ESCAPE) }
                Key("TAB") { special(KeyEvent.KEYCODE_TAB) }
                Key("CTRL", TerminalSessions.ctrl) { TerminalSessions.ctrl = !TerminalSessions.ctrl }
                Key("ALT", TerminalSessions.alt) { TerminalSessions.alt = !TerminalSessions.alt }
                Key("↑") { special(KeyEvent.KEYCODE_DPAD_UP) }
                Key("↓") { special(KeyEvent.KEYCODE_DPAD_DOWN) }
                Key("←") { special(KeyEvent.KEYCODE_DPAD_LEFT) }
                Key("→") { special(KeyEvent.KEYCODE_DPAD_RIGHT) }
            }
            Row(Modifier.fillMaxWidth()) {
                Key("/") { char('/') }
                Key("-") { char('-') }
                Key("|") { char('|') }
                Key("~") { char('~') }
                Key("HOME") { special(KeyEvent.KEYCODE_MOVE_HOME) }
                Key("END") { special(KeyEvent.KEYCODE_MOVE_END) }
                Key("PGUP") { special(KeyEvent.KEYCODE_PAGE_UP) }
                Key("PGDN") { special(KeyEvent.KEYCODE_PAGE_DOWN) }
                Key("PASTE") { TerminalSessions.paste(session) }
                Key("⌨") { showKeyboard() }
            }
        }
    }

    @Composable
    private fun RowScope.Key(label: String, active: Boolean = false, onClick: () -> Unit) {
        Text(
            label,
            color = if (active) Color(0xFF7CFC9A) else Color.White,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 11.dp),
            textAlign = TextAlign.Center,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }

    // ------------------------------------------------------------------ TerminalViewClient

    // Objek terpisah: onKeyUp milik klien terminal tidak boleh menimpa Activity.onKeyUp (tombol Back).
    private val viewClient = object : TerminalViewClient {
        override fun onScale(scale: Float): Float {
            if (scale in 0.9f..1.1f) return scale
            val density = resources.displayMetrics.density
            val step = if (scale > 1f) 2 else -2
            textSize = (textSize + step).coerceIn((8 * density).toInt(), (28 * density).toInt())
            terminal?.setTextSize(textSize)
            return 1.0f
        }

        override fun onSingleTapUp(e: MotionEvent) = showKeyboard()
        override fun shouldBackButtonBeMappedToEscape() = false
        override fun shouldEnforceCharBasedInput() = true
        override fun shouldUseCtrlSpaceWorkaround() = false
        override fun isTerminalViewSelected() = true
        override fun copyModeChanged(copyMode: Boolean) {}

        override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession): Boolean {
            if (keyCode == KeyEvent.KEYCODE_ENTER && !session.isRunning) {
                TerminalSessions.close(session)
                return true
            }
            return false
        }

        override fun onKeyUp(keyCode: Int, e: KeyEvent) = false
        override fun onLongPress(event: MotionEvent) = false

        override fun readControlKey(): Boolean = TerminalSessions.ctrl.also { TerminalSessions.ctrl = false }
        override fun readAltKey(): Boolean = TerminalSessions.alt.also { TerminalSessions.alt = false }
        override fun readShiftKey() = false
        override fun readFnKey() = false

        override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean {
            if ((codePoint == 10 || codePoint == 13) && !session.isRunning) {
                TerminalSessions.close(session)
                return true
            }
            return false
        }

        override fun onEmulatorSet() {}
        override fun logError(tag: String?, message: String?) { Log.e(tag, message.orEmpty()) }
        override fun logWarn(tag: String?, message: String?) { Log.w(tag, message.orEmpty()) }
        override fun logInfo(tag: String?, message: String?) {}
        override fun logDebug(tag: String?, message: String?) {}
        override fun logVerbose(tag: String?, message: String?) {}
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag, message, e) }
        override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag, "error", e) }
    }
}
