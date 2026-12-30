package com.nexus.agent.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class SpeakState { IDLE, SPEAKING, PAUSED }

/** Posisi pembacaan: kalimat/potongan ke-[index] dari [total]. */
data class SpeakProgress(val index: Int = 0, val total: Int = 0) {
    val fraction: Float get() = if (total <= 0) 0f else (index.coerceAtMost(total)).toFloat() / total
}

/**
 * Text-to-speech untuk membacakan jawaban agen.
 *
 * - Teks dipecah per kalimat agar jeda / lanjut / berhenti bekerja mulus.
 * - **Bookmark posisi**: ketika pembacaan dihentikan (tombol stop, pindah layar, dsb.) posisi terakhir
 *   disimpan. Menekan "bacakan" lagi pada pesan yang sama otomatis MELANJUTKAN dari posisi itu,
 *   bukan mengulang dari awal. Gunakan [speak] dengan `fromStart = true` / [restart] untuk mengulang.
 */
class Speaker(context: Context) {
    private var ready = false
    private var tts: TextToSpeech? = null

    private var pendingText: String? = null
    private var pendingOwner = ""
    private var pendingFromStart = false

    private val lock = Any()
    private val chunks = mutableListOf<String>()
    private var index = 0
    private var token = 0
    private var seq = 0
    private var currentUtterance = ""
    private var paused = false
    private var currentKey = 0
    private var currentMarkdown = ""

    // Bookmark posisi terakhir yang dihentikan.
    private var bmOwner = ""
    private var bmKey = 0
    private var bmIndex = 0

    private val _state = MutableStateFlow(SpeakState.IDLE)
    val state: StateFlow<SpeakState> = _state.asStateFlow()

    /** Teks yang sedang dibacakan (untuk pemutar mini di chat). */
    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    /** Id pemilik suara aktif, mis. id pesan di chat. */
    private val _activeId = MutableStateFlow("")
    val activeId: StateFlow<String> = _activeId.asStateFlow()

    private val _progress = MutableStateFlow(SpeakProgress())
    val progress: StateFlow<SpeakProgress> = _progress.asStateFlow()

    /** Id pesan yang punya bookmark (bisa dilanjutkan). Kosong bila tidak ada. */
    private val _resumeOwner = MutableStateFlow("")
    val resumeOwner: StateFlow<String> = _resumeOwner.asStateFlow()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            val engine = tts
            ready = status == TextToSpeech.SUCCESS && engine != null
            if (ready && engine != null) {
                pickLanguage(engine)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) = handleDone(utteranceId)
                    override fun onStop(utteranceId: String?, interrupted: Boolean) {}

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = handleDone(utteranceId)
                    override fun onError(utteranceId: String?, errorCode: Int) = handleDone(utteranceId)
                })
                val p = pendingText
                if (p != null) {
                    pendingText = null
                    speak(p, pendingOwner, pendingFromStart)
                }
            } else {
                // Mesin TTS tidak tersedia: bersihkan status agar UI tidak menggantung.
                pendingText = null
                synchronized(lock) { resetLocked() }
            }
        }
    }

    /** Pakai bahasa perangkat; bila tidak ada datanya coba Indonesia lalu Inggris. */
    private fun pickLanguage(t: TextToSpeech) {
        val candidates = listOf(Locale.getDefault(), Locale("id", "ID"), Locale.US)
        for (l in candidates) {
            val r = runCatching { t.setLanguage(l) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED) return
        }
    }

    private fun handleDone(utteranceId: String?) {
        synchronized(lock) {
            if (utteranceId != currentUtterance) return
            if (paused) return
            index++
            if (index < chunks.size) {
                speakChunkLocked()
            } else {
                clearBookmarkLocked()
                resetLocked()
            }
        }
    }

    private fun resetLocked() {
        chunks.clear()
        index = 0
        paused = false
        currentUtterance = ""
        currentMarkdown = ""
        _state.value = SpeakState.IDLE
        _text.value = ""
        _activeId.value = ""
        _progress.value = SpeakProgress()
    }

    private fun clearBookmarkLocked() {
        bmOwner = ""
        bmKey = 0
        bmIndex = 0
        _resumeOwner.value = ""
    }

    private fun saveBookmarkLocked() {
        if (_state.value != SpeakState.IDLE && chunks.isNotEmpty() && index < chunks.size) {
            bmOwner = _activeId.value
            bmKey = currentKey
            bmIndex = index
            _resumeOwner.value = bmOwner
        }
    }

    private fun speakChunkLocked() {
        val t = tts ?: run { resetLocked(); return }
        val chunk = chunks.getOrNull(index) ?: run { clearBookmarkLocked(); resetLocked(); return }
        seq++
        val id = "nexus-$token-$index-$seq"
        currentUtterance = id
        _progress.value = SpeakProgress(index, chunks.size)
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, id)
        }
        val r = runCatching { t.speak(chunk, TextToSpeech.QUEUE_FLUSH, params, id) }.getOrDefault(TextToSpeech.ERROR)
        if (r != TextToSpeech.SUCCESS) resetLocked()
    }

    /** Pecah markdown menjadi potongan kalimat pendek yang enak dibacakan. */
    private fun cleanChunks(markdown: String): List<String> {
        val stripped = markdown
            .replace(Regex("(?s)```.*?```"), "\n(blok kode)\n")
            .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), " (gambar) ")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            .replace(Regex("https?://\\S+"), " tautan ")
            .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s*"), "")
            .replace(Regex("(?m)^\\s*[-*•]\\s+"), "")
            .replace(Regex("[*`>|~]+"), "")
        val clean = stripped.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ") { line -> if (line.last() in ".!?…:;,") line else "$line." }
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(20_000)
        if (clean.isEmpty()) return emptyList()
        val sentences = Regex("[^.!?…]+[.!?…]*").findAll(clean).map { it.value.trim() }.filter { it.isNotEmpty() }.toList()
        if (sentences.isEmpty()) return clean.chunked(600)
        // Gabungkan kalimat yang terlalu pendek agar tidak terlalu banyak jeda.
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        for (s in sentences) {
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(s)
            if (sb.length >= 160) {
                out += sb.toString()
                sb.clear()
            }
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out.flatMap { if (it.length > 600) it.chunked(600) else listOf(it) }
    }

    /**
     * Bacakan teks. [ownerId] dipakai UI untuk menandai pesan yang sedang dibacakan.
     * Bila pesan yang sama pernah dihentikan di tengah, pembacaan MELANJUTKAN dari posisi itu
     * kecuali [fromStart] = true.
     */
    fun speak(markdown: String, ownerId: String = "", fromStart: Boolean = false) {
        val parts = cleanChunks(markdown)
        if (parts.isEmpty()) return
        if (!ready) {
            pendingText = markdown
            pendingOwner = ownerId
            pendingFromStart = fromStart
            _activeId.value = ownerId
            _text.value = markdown.take(300)
            _state.value = SpeakState.SPEAKING
            return
        }
        synchronized(lock) {
            val key = markdown.hashCode()
            val resumeAt = if (!fromStart && bmKey == key && bmOwner == ownerId && bmIndex in 1 until parts.size) bmIndex else 0
            token++
            chunks.clear()
            chunks.addAll(parts)
            currentKey = key
            currentMarkdown = markdown
            index = resumeAt
            clearBookmarkLocked()
            paused = false
            _activeId.value = ownerId
            _text.value = markdown.take(300)
            _state.value = SpeakState.SPEAKING
            speakChunkLocked()
        }
    }

    /** Ulangi pembacaan yang sedang aktif dari kalimat pertama. */
    fun restart() {
        val md: String
        val owner: String
        synchronized(lock) {
            md = currentMarkdown
            owner = _activeId.value
        }
        if (md.isNotBlank()) speak(md, owner, fromStart = true)
    }

    /** Jeda pembacaan; posisi kalimat dipertahankan. */
    fun pause() {
        synchronized(lock) {
            if (_state.value != SpeakState.SPEAKING) return
            paused = true
            _state.value = SpeakState.PAUSED
            runCatching { tts?.stop() }
        }
    }

    /** Lanjutkan dari kalimat tempat jeda. */
    fun resume() {
        if (!ready) return
        synchronized(lock) {
            if (!paused || chunks.isEmpty()) return
            paused = false
            _state.value = SpeakState.SPEAKING
            speakChunkLocked()
        }
    }

    /** Tombol putar/jeda: mulai (atau lanjutkan dari bookmark), jeda, atau lanjutkan. */
    fun toggle(ownerId: String, markdown: String) {
        val st = _state.value
        when {
            st == SpeakState.IDLE || _activeId.value != ownerId -> speak(markdown, ownerId)
            st == SpeakState.SPEAKING -> pause()
            st == SpeakState.PAUSED -> resume()
        }
    }

    /**
     * Hentikan suara. Posisi terakhir disimpan sehingga memutar lagi pesan yang sama
     * akan melanjutkan. Dengan [forget] = true posisi dibuang.
     */
    fun stop(forget: Boolean = false) {
        pendingText = null
        synchronized(lock) {
            if (forget) clearBookmarkLocked() else saveBookmarkLocked()
            token++
            resetLocked()
        }
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        stop(forget = true)
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
    }
}

class VoiceController(
    val listening: State<Boolean>,
    /** Tingkat volume suara 0..1 untuk animasi mikrofon. */
    val level: State<Float>,
    val toggle: () -> Unit,
)

/** Input suara (speech-to-text). [onResult] menerima teks parsial dan final. */
@Composable
fun rememberVoice(onResult: (text: String, final: Boolean) -> Unit): VoiceController {
    val ctx = LocalContext.current
    val listening = remember { mutableStateOf(false) }
    val level = remember { mutableFloatStateOf(0f) }
    val latest = rememberUpdatedState(onResult)
    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(ctx)) SpeechRecognizer.createSpeechRecognizer(ctx) else null
    }

    DisposableEffect(recognizer) {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                level.floatValue = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                level.floatValue = 0f
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) {
                listening.value = false
                level.floatValue = 0f
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Izin mikrofon belum diberikan"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Pengenalan suara butuh jaringan"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        runCatching { recognizer.cancel() }
                        "Pengenalan suara sedang sibuk, coba lagi"
                    }
                    else -> "Pengenalan suara gagal (kode $error)"
                }
                if (msg != null) Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
            }

            override fun onResults(results: Bundle?) {
                listening.value = false
                level.floatValue = 0f
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (t.isNotBlank()) latest.value(t, true)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (t.isNotBlank()) latest.value(t, false)
            }
        })
        onDispose { runCatching { recognizer?.destroy() } }
    }

    fun begin() {
        if (recognizer == null) {
            Toast.makeText(ctx, "Pengenalan suara tidak tersedia di perangkat ini", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        }
        runCatching { recognizer.cancel() }
        runCatching { recognizer.startListening(intent) }
            .onSuccess { listening.value = true }
            .onFailure { Toast.makeText(ctx, "Gagal memulai pengenalan suara", Toast.LENGTH_SHORT).show() }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) begin() else Toast.makeText(ctx, "Izin mikrofon ditolak", Toast.LENGTH_SHORT).show()
    }

    return remember(recognizer) {
        VoiceController(listening, level as State<Float>) {
            if (listening.value) {
                runCatching { recognizer?.stopListening() }
                listening.value = false
                level.floatValue = 0f
            } else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                begin()
            } else {
                launcher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}
