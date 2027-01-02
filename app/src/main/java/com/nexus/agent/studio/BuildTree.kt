package com.nexus.agent.studio

import kotlinx.coroutines.flow.MutableStateFlow

/** Satu task Gradle pada pohon build. [status] "RUNNING", "OK", "FAILED", "UP-TO-DATE", "NO-SOURCE", dll. */
data class TaskNode(val path: String, val status: String, val millis: Long = 0) {
    val module get() = path.substringBeforeLast(':').ifEmpty { ":" }
    val name get() = path.substringAfterLast(':')
}

object BuildTreeParser {
    fun isMarker(line: String) = line.startsWith("##TASK ")

    /** Terapkan satu baris "##TASK start|path" atau "##TASK end|path|status|ms". */
    fun apply(nodes: List<TaskNode>, line: String): List<TaskNode> {
        if (!isMarker(line)) return nodes
        val parts = line.removePrefix("##TASK ").trim().split('|')
        if (parts.size < 2) return nodes
        val path = parts[1]
        val node = when (parts[0]) {
            "start" -> TaskNode(path, "RUNNING")
            "end" -> TaskNode(path, parts.getOrNull(2) ?: "OK", parts.getOrNull(3)?.toLongOrNull() ?: 0)
            else -> return nodes
        }
        val index = nodes.indexOfFirst { it.path == path }
        return if (index < 0) nodes + node else nodes.toMutableList().also { it[index] = node }
    }

    /** Task yang masih "berjalan" setelah proses berhenti dianggap terputus. */
    fun finish(nodes: List<TaskNode>): List<TaskNode> = nodes.map { if (it.status == "RUNNING") it.copy(status = "TERPUTUS") else it }
}

object BuildTracker {
    /** Proyek pemilik pohon task saat ini. */
    val project = MutableStateFlow("")
    val tasks = MutableStateFlow<List<TaskNode>>(emptyList())
}
