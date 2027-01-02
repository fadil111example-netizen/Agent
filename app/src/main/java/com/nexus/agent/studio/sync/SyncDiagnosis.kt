package com.nexus.agent.studio.sync

enum class SyncFix(val label: String) {
    RETRY("Coba lagi"),
    INSTALL_TOOLCHAIN("Pasang toolchain"),
    INSTALL_SDK("Pasang Android SDK"),
    INSTALL_NDK("Pasang NDK"),
    USE_JDK17("Pakai JDK 17"),
    USE_JDK21("Pakai JDK 21"),
    SET_GRADLE_VERSION("Ubah versi Gradle"),
    OPEN_FILE("Buka baris bermasalah"),
}

data class Diagnosis(val title: String, val explanation: String, val fix: SyncFix, val argument: String = "", val line: Int = 0)

/** Menjelaskan kegagalan sync/build Gradle dalam Bahasa Indonesia. */
object SyncDiagnoser {
    private val gradleMin = Regex("Minimum supported Gradle version is ([0-9.]+)")
    private val target = Regex("Failed to find (?:target with hash string|Platform SDK with path:?) ['\"]?(?:platforms;)?android-(\\d+)")
    private val location = Regex("(?:Build|Settings) file '([^']+)' line: (\\d+)")
    private val missing = Regex("Could not find ([\\w.\\-]+:[\\w.\\-]+(?::[\\w.\\-]+)?)")
    private val plugin = Regex("Plugin \\[id: '([^']+)'(?:, version: '([^']+)')?[^\\]]*\\] was not found")

    fun diagnose(lines: List<String>): Diagnosis {
        val text = lines.joinToString("\n")
        fun has(vararg needles: String) = needles.any { text.contains(it, ignoreCase = true) }

        gradleMin.find(text)?.let {
            val v = it.groupValues[1].trimEnd('.')
            return Diagnosis("Versi Gradle terlalu lama", "Android Gradle Plugin proyek ini butuh Gradle $v atau lebih baru.", SyncFix.SET_GRADLE_VERSION, v)
        }
        if (has("No space left on device")) {
            return Diagnosis("Penyimpanan penuh", "Tidak ada ruang untuk cache Gradle. Kosongkan penyimpanan lalu coba lagi.", SyncFix.RETRY)
        }
        if (has("OutOfMemoryError", "Java heap space", "daemon disappeared unexpectedly", "Metaspace", "exit value 137")) {
            return Diagnosis("Memori habis", "Proses Gradle kehabisan RAM. Tutup aplikasi lain, lalu coba lagi.", SyncFix.RETRY)
        }
        if (has("Linux belum terpasang", "Android SDK belum dipasang") || Regex("JDK \\d+ belum dipasang").containsMatchIn(text)) {
            return Diagnosis("Toolchain belum lengkap", "Linux, JDK, atau Android SDK belum terpasang di aplikasi.", SyncFix.INSTALL_TOOLCHAIN)
        }
        if (has("butuh NDK", "butuh CMake", "NDK is not installed", "No version of NDK matched", "NDK not configured")) {
            return Diagnosis("NDK belum ada", "Proyek memakai kode C/C++ dan membutuhkan NDK.", SyncFix.INSTALL_NDK)
        }
        if (target.containsMatchIn(text) || has("licences have not been accepted", "licenses have not been accepted", "Failed to install the following Android SDK")) {
            val api = target.find(text)?.groupValues?.get(1)
            return Diagnosis(
                "Android SDK kurang",
                if (api != null) "Platform android-$api belum terpasang." else "Ada paket Android SDK yang belum terpasang.",
                SyncFix.INSTALL_SDK,
            )
        }
        if (has("requires Java 21", "invalid source release: 21", "requires JDK 21")) {
            return Diagnosis("Butuh JDK 21", "Proyek ini dikonfigurasi untuk Java 21.", SyncFix.USE_JDK21)
        }
        if (has("Unsupported class file major version 65", "Unsupported class file major version 66")) {
            return Diagnosis("JDK terlalu baru", "Versi Gradle/AGP proyek belum mendukung JDK ini.", SyncFix.USE_JDK17)
        }
        if (has("No cached version", "available for offline mode")) {
            return Diagnosis("Cache offline belum lengkap", "Ada dependensi yang belum pernah diunduh. Sambungkan internet lalu coba lagi.", SyncFix.RETRY)
        }
        if (has("UnknownHostException", "Unable to resolve host", "Could not resolve host", "Network is unreachable", "Connect timed out", "Read timed out", "Connection refused", "Connection reset")) {
            return Diagnosis("Tidak ada koneksi", "Gradle tidak bisa menjangkau repositori. Periksa internet lalu coba lagi.", SyncFix.RETRY)
        }
        plugin.find(text)?.let {
            return Diagnosis(
                "Plugin tidak ditemukan",
                "Plugin ${it.groupValues[1]} ${it.groupValues[2]} tidak ada di repositori. Periksa versi dan blok pluginManagement.",
                SyncFix.RETRY,
            )
        }
        if (has("was compiled with an incompatible version of Kotlin", "requires Kotlin version")) {
            return Diagnosis("Versi Kotlin tidak cocok", "Versi Kotlin, compiler Compose, atau pustaka tidak serasi. Samakan versinya di berkas Gradle.", SyncFix.RETRY)
        }
        missing.find(text)?.let {
            return Diagnosis("Dependensi tidak ditemukan", "${it.groupValues[1]} tidak ada di repositori. Periksa ejaan dan versinya.", SyncFix.RETRY)
        }
        location.find(text)?.let {
            return Diagnosis(
                "Kesalahan di skrip Gradle", "Gradle berhenti saat membaca berkas build.", SyncFix.OPEN_FILE,
                it.groupValues[1], it.groupValues[2].toIntOrNull() ?: 1,
            )
        }
        val reason = lines.indexOfFirst { it.startsWith("* What went wrong") }
            .takeIf { it >= 0 }?.let { lines.drop(it + 1).take(3).joinToString(" ").trim() }
        return Diagnosis("Sync gagal", reason?.take(240) ?: "Lihat log rinci untuk penyebabnya.", SyncFix.RETRY)
    }
}
