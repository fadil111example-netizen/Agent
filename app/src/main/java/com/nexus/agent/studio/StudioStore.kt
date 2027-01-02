package com.nexus.agent.studio

import com.nexus.agent.Graph
import com.nexus.agent.studio.core.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class EditorPrefs(
    val theme: String = "auto",
    val fontSize: Int = 13,
    val font: String = "mono",
    val wordWrap: Boolean = false,
    val tabSize: Int = 4,
    val autoSave: Boolean = true,
    val haptics: Boolean = true,
    val showHidden: Boolean = true,
    val lineNumbers: Boolean = true,
    val guideShown: Boolean = false,
    val gitName: String = "",
    val gitEmail: String = "",
    val autoFixAttempts: Int = 3,
    val autoSync: Boolean = true,
    val onboarded: Boolean = false,
)

@Serializable
data class TabState(val path: String, val line: Int = 0, val column: Int = 0, val scrollY: Int = 0, val pinned: Boolean = false)

@Serializable
data class WorkspaceSession(
    val tabs: List<TabState> = emptyList(),
    val active: String = "",
    val expanded: List<String> = emptyList(),
    val jdk: Int = 17,
    val task: String = "",
    val recentFiles: List<String> = emptyList(),
)

@Serializable
data class BuildRecord(val project: String, val action: String, val success: Boolean, val seconds: Long, val errors: Int, val time: Long)

@Serializable
data class StudioData(
    val prefs: EditorPrefs = EditorPrefs(),
    val pinned: List<String> = emptyList(),
    val recent: Map<String, Long> = emptyMap(),
    val bookmarks: Map<String, List<Int>> = emptyMap(),
    val history: List<BuildRecord> = emptyList(),
    val sessions: Map<String, WorkspaceSession> = emptyMap(),
    val sort: String = "recent",
    /** Proyek → modul terpilih. */
    val activeModule: Map<String, String> = emptyMap(),
    /** "proyek|modul" → nama varian terpilih. */
    val variants: Map<String, String> = emptyMap(),
)

/** Pengaturan & keadaan Studio yang bertahan setelah aplikasi ditutup. */
object StudioStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val file: File by lazy { File(Graph.app.filesDir, "studio/state.json") }

    val state: MutableStateFlow<StudioData> by lazy {
        MutableStateFlow(runCatching { json.decodeFromString(StudioData.serializer(), file.readText()) }.getOrDefault(StudioData()))
    }

    private val writeLock = Any()

    fun update(block: (StudioData) -> StudioData) {
        state.update(block)
        Graph.scope.launch(Dispatchers.IO) { flush() }
    }

    /** Tulis keadaan terbaru; aman dipanggil dari banyak thread. */
    fun flush() = synchronized(writeLock) {
        runCatching { Paths.atomicWrite(file, json.encodeToString(StudioData.serializer(), state.value).toByteArray()) }
        Unit
    }

    fun prefs(block: (EditorPrefs) -> EditorPrefs) = update { it.copy(prefs = block(it.prefs)) }

    fun touchRecent(path: String) = update { it.copy(recent = it.recent + (path to System.currentTimeMillis())) }

    fun togglePin(path: String) = update {
        it.copy(pinned = if (path in it.pinned) it.pinned - path else it.pinned + path)
    }

    fun toggleBookmark(path: String, line: Int) = update { d ->
        val now = d.bookmarks[path].orEmpty()
        val next = if (line in now) now - line else (now + line).sorted()
        d.copy(bookmarks = if (next.isEmpty()) d.bookmarks - path else d.bookmarks + (path to next))
    }

    fun addHistory(r: BuildRecord) = update { it.copy(history = (listOf(r) + it.history).take(60)) }

    /** Pindahkan pin, riwayat buka, penanda, dan sesi setelah ganti nama. */
    fun remap(from: String, to: String) = update { d ->
        fun m(p: String) = Paths.remap(p, from, to)
        d.copy(
            pinned = d.pinned.map(::m),
            recent = d.recent.mapKeys { m(it.key) },
            bookmarks = d.bookmarks.mapKeys { m(it.key) },
            sessions = d.sessions.entries.associate { (k, s) ->
                m(k) to s.copy(
                    tabs = s.tabs.map { it.copy(path = m(it.path)) },
                    active = m(s.active),
                    expanded = s.expanded.map(::m),
                )
            },
        )
    }
}
