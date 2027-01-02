package com.nexus.agent.studio.core

data class Symbol(val name: String, val kind: String, val line: Int, val depth: Int = 0)

object CodeOps {
    /** Komentari / buka komentar sekumpulan baris. */
    fun toggleComment(lines: List<String>, lang: Lang): List<String> {
        val filled = lines.filter { it.isNotBlank() }
        if (filled.isEmpty()) return lines
        val lc = lang.lineComment
        if (lc != null) {
            val all = filled.all { it.trimStart().startsWith(lc) }
            val indent = filled.minOf { l -> l.length - l.trimStart().length }
            return lines.map { l ->
                when {
                    l.isBlank() -> l
                    all -> {
                        val at = l.indexOf(lc)
                        var rest = l.substring(at + lc.length)
                        if (rest.startsWith(" ")) rest = rest.substring(1)
                        l.substring(0, at) + rest
                    }
                    else -> l.substring(0, indent) + "$lc " + l.substring(indent)
                }
            }
        }
        val (open, close) = lang.block ?: return lines
        val joined = lines.joinToString("\n")
        val t = joined.trim()
        val out = if (t.startsWith(open) && t.endsWith(close) && t.length >= open.length + close.length) {
            val lead = joined.indexOf(open)
            val tail = joined.lastIndexOf(close)
            joined.substring(0, lead) + joined.substring(lead + open.length, tail).removePrefix(" ").removeSuffix(" ") +
                joined.substring(tail + close.length)
        } else {
            val lead = joined.length - joined.trimStart().length
            joined.substring(0, lead) + "$open " + joined.substring(lead) + " $close"
        }
        return out.split('\n')
    }

    private val kotlinDecl = Regex("^(\\s*)(?:@\\w+(?:\\([^)]*\\))?\\s+)*(?:(?:public|private|protected|internal|abstract|open|final|data|sealed|enum|annotation|override|suspend|inline|operator|companion|const|lateinit|inner|value)\\s+)*(class|interface|object|fun)\\s+(?:<[^>]*>\\s*)?(?:[\\w<>?, ]+\\.)?([A-Za-z_]\\w*)?")
    private val javaType = Regex("^(\\s*)(?:@\\w+\\s+)*(?:(?:public|private|protected|abstract|final|static|sealed)\\s+)*(class|interface|enum|record)\\s+([A-Za-z_]\\w*)")
    private val javaMethod = Regex("^(\\s+)(?:@\\w+\\s+)*(?:(?:public|private|protected|static|final|abstract|synchronized|native)\\s+)*(?:<[^>]*>\\s*)?[A-Za-z_][\\w<>\\[\\], ?.]*\\s+([a-zA-Z_]\\w*)\\s*\\([^;]*$")
    private val cFunc = Regex("^()(?:(?:static|inline|extern|virtual|constexpr)\\s+)*[A-Za-z_][\\w:<>*& ]*[\\s*&]([A-Za-z_~][\\w:~]*)\\s*\\([^;]*$")
    private val cType = Regex("^(\\s*)(class|struct|namespace|enum)\\s+([A-Za-z_]\\w*)")
    private val pyDecl = Regex("^(\\s*)(?:async\\s+)?(def|class)\\s+([A-Za-z_]\\w*)")
    private val jsDecl = Regex("^(\\s*)(?:export\\s+)?(?:default\\s+)?(?:async\\s+)?(function|class|interface|type|enum)\\s+([A-Za-z_$][\\w$]*)")
    private val jsArrow = Regex("^(\\s*)(?:export\\s+)?(?:const|let|var)\\s+([A-Za-z_$][\\w$]*)\\s*=\\s*(?:async\\s*)?(?:\\([^)]*\\)|[A-Za-z_$][\\w$]*)\\s*=>")
    private val xmlId = Regex("android:id=\"@\\+id/(\\w+)\"")
    private val heading = Regex("^(#{1,6})\\s+(.*)")
    private val smali = Regex("^\\.(method|field)\\s+(?:[a-z-]+\\s+)*([^\\s(:]+)")
    private val shellFn = Regex("^(?:function\\s+)?([A-Za-z_]\\w*)\\s*\\(\\)")
    private val control = setOf("if", "for", "while", "switch", "return", "else", "new", "catch", "do")

    fun outline(text: String, lang: Lang, limit: Int = 2000): List<Symbol> {
        val out = mutableListOf<Symbol>()
        var number = 0
        for (line in text.lineSequence()) {
            number++
            if (out.size >= limit) break
            if (line.length > 600) continue
            fun add(name: String, kind: String, indent: String = "") {
                if (name.isNotBlank() && name !in control) out += Symbol(name, kind, number, indent.length / 4)
            }
            when (lang) {
                Lang.KOTLIN, Lang.GRADLE -> kotlinDecl.find(line)?.let { add(it.groupValues[3], it.groupValues[2], it.groupValues[1]) }
                Lang.JAVA -> javaType.find(line)?.let { add(it.groupValues[3], it.groupValues[2], it.groupValues[1]) }
                    ?: javaMethod.find(line)?.let {
                        if (line.trimStart().substringBefore(' ') !in control) add(it.groupValues[2], "method", it.groupValues[1])
                    }
                Lang.CPP -> cType.find(line)?.let { add(it.groupValues[3], it.groupValues[2], it.groupValues[1]) }
                    ?: cFunc.find(line)?.let { if (line.substringBefore(' ').trim() !in control) add(it.groupValues[2], "function") }
                Lang.PYTHON -> pyDecl.find(line)?.let { add(it.groupValues[3], it.groupValues[2], it.groupValues[1]) }
                Lang.JAVASCRIPT, Lang.TYPESCRIPT -> jsDecl.find(line)?.let { add(it.groupValues[3], it.groupValues[2], it.groupValues[1]) }
                    ?: jsArrow.find(line)?.let { add(it.groupValues[2], "function", it.groupValues[1]) }
                Lang.XML, Lang.HTML -> xmlId.findAll(line).forEach { add(it.groupValues[1], "id") }
                Lang.MARKDOWN -> heading.find(line)?.let { out += Symbol(it.groupValues[2], "judul", number, it.groupValues[1].length - 1) }
                Lang.SMALI -> smali.find(line)?.let { add(it.groupValues[2], it.groupValues[1]) }
                Lang.SHELL -> shellFn.find(line)?.let { add(it.groupValues[1], "function") }
                else -> Unit
            }
        }
        return out
    }

    private val inputCall = Regex("\\breadLine\\s*\\(|\\breadln(OrNull)?\\s*\\(|\\bScanner\\s*\\(\\s*System\\.`?in|System\\.`?in\\b|(?<![.\\w])input\\s*\\(|\\bstd::cin\\b|\\bprocess\\.stdin\\b")

    /** Apakah kode membaca masukan pengguna (harus dijalankan di terminal interaktif). */
    fun needsInput(source: CharSequence) = inputCall.containsMatchIn(source)

    private val identifier = Regex("[A-Za-z_][A-Za-z0-9_]{2,}")

    /** Kata yang cocok awalan, untuk auto-complete. */
    fun identifiers(text: CharSequence, prefix: String, limit: Int = 60): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val seen = LinkedHashSet<String>()
        for (m in identifier.findAll(text)) {
            val w = m.value
            if (w.length > prefix.length && w.startsWith(prefix, ignoreCase = true)) seen += w
            if (seen.size >= limit) break
        }
        return seen.toList()
    }

    /** Nama identifier pada posisi kolom (untuk "ke definisi"). */
    fun wordAt(line: CharSequence, column: Int): String {
        var a = column.coerceIn(0, line.length)
        var b = a
        while (a > 0 && (line[a - 1].isLetterOrDigit() || line[a - 1] == '_')) a--
        while (b < line.length && (line[b].isLetterOrDigit() || line[b] == '_')) b++
        return line.subSequence(a, b).toString()
    }
}
