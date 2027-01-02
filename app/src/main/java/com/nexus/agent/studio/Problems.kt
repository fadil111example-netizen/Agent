package com.nexus.agent.studio

data class Problem(
    val file: String,
    val line: Int,
    val message: String,
    val warning: Boolean = false,
    val column: Int = 0,
    val hint: String = "",
)

/** Parser keluaran Kotlin, javac, AAPT2, CMake/NDK, Gradle, Python, dan Node. */
object ProblemParser {
    private val kotlin = Regex("^([ew]): (?:file://)?(/[^:]+):(\\d+)(?::(\\d+))?:? (.*)")
    private val kotlinOld = Regex("^([ew]): (?:file://)?(/[^:]+): \\((\\d+), (\\d+)\\): (.*)")
    private val compiler = Regex("^(/[^:]+\\.(?:java|kt|xml|cpp|cc|c|h|hpp|kts|gradle)):(\\d+)(?::(\\d+))?(?:-\\d+)?: ?(error|warning|fatal error)?:? ?(.*)")
    private val aapt = Regex("^ERROR:\\s*(/[^:]+):(\\d+)(?::(\\d+))?(?:-\\d+)?:? (.*)")
    private val cmake = Regex("^CMake (Error|Warning)(?: \\(dev\\))? at ([^:]+):(\\d+)")
    private val gradleFile = Regex("^(?:\\* Where:\\s*)?(?:Build|Settings) file '([^']+)' line: (\\d+)")
    private val python = Regex("^File \"([^\"]+)\", line (\\d+)")
    private val pyError = Regex("^([A-Za-z_]*(?:Error|Exception|Interrupt)|SystemExit)(: .*)?$")
    private val nodeFrame = Regex("^at .*?\\(?((?:/|file://)[^():]+\\.(?:js|mjs|cjs|ts)):(\\d+):(\\d+)\\)?")
    private val nodeHead = Regex("^((?:/|file://)[^:]+\\.(?:js|mjs|cjs|ts)):(\\d+)$")
    private val jsError = Regex("^(?:Uncaught )?([A-Za-z]*Error): (.*)")

    fun parse(lines: List<String>, projectDir: String? = null): List<Problem> {
        val out = LinkedHashMap<String, Problem>()
        var pyFrame: Pair<String, Int>? = null
        var nodeAt: Pair<String, Int>? = null
        var cmakeAt: Problem? = null
        var gradleAt: Pair<String, Int>? = null
        var gradleWrong = false

        fun resolve(path: String): String {
            var p = path.removePrefix("file://").replace("%20", " ")
            if (!p.startsWith("/") && projectDir != null) p = "$projectDir/$p"
            return p
        }

        fun add(file: String, line: Int, message: String, warning: Boolean = false, column: Int = 0) {
            val p = Problem(resolve(file), line, message.trim(), warning, column, hint(message))
            out.putIfAbsent("${p.file}:${p.line}:${p.message}", p)
        }

        for (raw in lines) {
            val l = raw.trim()
            if (l.isEmpty()) continue
            if (cmakeAt != null) {
                add(cmakeAt.file, cmakeAt.line, l, cmakeAt.warning)
                cmakeAt = null
                continue
            }
            val k = kotlin.find(l) ?: kotlinOld.find(l)
            if (k != null) {
                val (kind, file, line, col, msg) = k.destructured
                add(file, line.toInt(), msg, kind == "w", col.toIntOrNull() ?: 0)
                continue
            }
            val a = aapt.find(l)
            if (a != null) {
                val (file, line, col, msg) = a.destructured
                add(file, line.toInt(), msg, false, col.toIntOrNull() ?: 0)
                continue
            }
            val c = compiler.find(l)
            if (c != null) {
                val (file, line, col, kind, msg) = c.destructured
                add(file, line.toInt(), msg, kind == "warning", col.toIntOrNull() ?: 0)
                continue
            }
            cmake.find(l)?.let {
                cmakeAt = Problem(it.groupValues[2], it.groupValues[3].toInt(), "", it.groupValues[1] == "Warning")
            }
            gradleFile.find(l)?.let { gradleAt = it.groupValues[1] to it.groupValues[2].toInt() }
            if (l == "* What went wrong:") {
                gradleWrong = true
                continue
            }
            if (gradleWrong) {
                gradleWrong = false
                gradleAt?.let { add(it.first, it.second, l) }
                continue
            }
            python.find(l)?.let { pyFrame = it.groupValues[1] to it.groupValues[2].toInt() }
            nodeHead.find(l)?.let { nodeAt = it.groupValues[1] to it.groupValues[2].toInt() }
            val frame = pyFrame
            if (frame != null && pyError.matches(l)) {
                add(frame.first, frame.second, l)
                pyFrame = null
                continue
            }
            val js = jsError.find(l)
            val head = nodeAt
            if (js != null && head != null) {
                add(head.first, head.second, l)
                nodeAt = null
                continue
            }
            if (js != null) nodeAt = "" to 0
            if (nodeAt?.first == "") {
                nodeFrame.find(l)?.let {
                    if (!it.groupValues[1].contains("node:")) {
                        add(it.groupValues[1], it.groupValues[2].toInt(), "Kesalahan saat dijalankan", false, it.groupValues[3].toInt())
                        nodeAt = null
                    }
                }
            }
        }
        return out.values.sortedBy { it.warning }.take(100)
    }

    fun hint(message: String): String {
        val m = message.lowercase()
        return when {
            "unresolved reference" in m || "cannot find symbol" in m || "was not declared" in m ->
                "Periksa ejaan, tambahkan import, atau pastikan dependensinya ada di build.gradle."
            "type mismatch" in m || "incompatible types" in m || "argument type mismatch" in m -> "Sesuaikan tipe data atau konversi secara eksplisit."
            "';' expected" in m || "expecting" in m -> "Periksa kurung, titik koma, atau tanda kutip di baris ini dan baris sebelumnya."
            "resource" in m && "not found" in m -> "Pastikan resource ada di res/ dan namanya huruf kecil tanpa spasi."
            "modulenotfounderror" in m || "cannot find module" in m -> "Pasang paket yang dibutuhkan lewat Terminal (pip install / npm install)."
            "indentationerror" in m -> "Samakan indentasi (pakai spasi saja)."
            "could not resolve" in m -> "Cek koneksi internet, koordinat dependensi, dan repositori di settings.gradle."
            "outofmemory" in m || "java heap space" in m -> "Tutup aplikasi lain atau kurangi paralelisme build."
            "nullable receiver" in m -> "Gunakan ?. atau periksa null terlebih dahulu."
            "val cannot be reassigned" in m -> "Ubah val menjadi var bila memang perlu diubah."
            "undefined reference" in m -> "Daftarkan berkas sumber/pustaka di CMakeLists.txt."
            else -> ""
        }
    }
}
