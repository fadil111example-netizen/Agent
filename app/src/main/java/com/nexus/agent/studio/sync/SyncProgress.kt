package com.nexus.agent.studio.sync

enum class SyncStage(val title: String) {
    PREPARE("Menyiapkan"),
    DOWNLOAD_GRADLE("Mengunduh Gradle"),
    CONFIGURE("Konfigurasi"),
    RESOLVE("Resolusi dependensi"),
    INDEX("Indexing"),
}

data class SyncProgress(
    val stage: SyncStage = SyncStage.PREPARE,
    val detail: String = "",
    val file: String = "",
    val downloaded: Int = 0,
)

/** Mengubah baris keluaran nx-build.sh / Gradle menjadi tahap sync. Tahap tidak pernah mundur. */
object SyncProgressParser {
    private val marker = Regex("^##SYNC ([a-z]+)\\|(.*)$")
    private val download = Regex("^(?:Downloading|Download) (https?://\\S+)")
    private val toolchain = Regex("^##PROGRESS \\d+\\|(.*)$")

    fun apply(current: SyncProgress, raw: String): SyncProgress {
        val line = raw.trim()
        fun to(stage: SyncStage, detail: String) =
            current.copy(stage = maxOf(current.stage, stage), detail = if (stage >= current.stage) detail else current.detail)

        marker.find(line)?.let { m ->
            val value = m.groupValues[2].trim()
            return when (m.groupValues[1]) {
                "prepare" -> to(SyncStage.PREPARE, value)
                "gradle" -> to(SyncStage.DOWNLOAD_GRADLE, value).copy(file = value)
                "config" -> to(SyncStage.CONFIGURE, value)
                "resolve" -> to(SyncStage.RESOLVE, value)
                "index" -> to(SyncStage.INDEX, value)
                "file" -> current.copy(file = value, downloaded = current.downloaded + 1)
                else -> current
            }
        }
        toolchain.find(line)?.let { return current.copy(detail = it.groupValues[1]) }
        download.find(line)?.let {
            return current.copy(file = it.groupValues[1].substringAfterLast('/'), downloaded = current.downloaded + 1)
        }
        if (line.startsWith("> Configure project")) return to(SyncStage.CONFIGURE, line.removePrefix("> Configure project").trim())
        return current
    }

    /** Baris penanda internal tidak ikut ditampilkan di log. */
    fun visible(line: String): Boolean = !line.startsWith("##SYNC file|") && !line.startsWith("##SYNC config|")
}
