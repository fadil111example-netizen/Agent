package com.nexus.agent.studio.core

enum class Tok { TEXT, KEYWORD, STRING, COMMENT, NUMBER, TYPE, FUNCTION, ANNOTATION, TAG, ATTR, OPERATOR, HEADING }

data class Token(val start: Int, val type: Tok)

/**
 * Lexer satu baris dengan keadaan lintas-baris, sehingga editor hanya perlu
 * mewarnai ulang baris yang berubah (inkremental).
 */
object Lexer {
    const val NORMAL = 0
    const val BLOCK = 1
    const val TRIPLE_DQ = 2
    const val TRIPLE_SQ = 3
    const val IN_TAG = 4
    const val FENCE = 5
    const val TEMPLATE = 6

    fun tokenize(line: CharSequence, state: Int, lang: Lang): Pair<List<Token>, Int> {
        val out = ArrayList<Token>(16)
        fun emit(at: Int, t: Tok) {
            if (out.isEmpty() || out.last().type != t) out.add(Token(at, t))
        }
        val n = line.length
        // Baris sangat panjang (mis. berkas minified) tidak diwarnai agar tetap lancar.
        if (n > 4000) return listOf(Token(0, Tok.TEXT)) to state
        val st = when (lang) {
            Lang.XML, Lang.HTML -> xml(line, state, ::emit)
            Lang.MARKDOWN -> markdown(line, state, ::emit)
            Lang.PLAIN -> {
                emit(0, Tok.TEXT)
                NORMAL
            }
            else -> code(line, state, lang, ::emit)
        }
        if (out.isEmpty() || out.first().start != 0) out.add(0, Token(0, Tok.TEXT))
        return out to st
    }

    private fun CharSequence.at(i: Int, s: String): Boolean {
        if (i + s.length > length) return false
        for (k in s.indices) if (this[i + k] != s[k]) return false
        return true
    }

    private fun CharSequence.find(s: String, from: Int): Int {
        var i = from
        while (i + s.length <= length) {
            if (at(i, s)) return i
            i++
        }
        return -1
    }

    private fun quoted(line: CharSequence, from: Int, q: Char): Int {
        var i = from + 1
        while (i < line.length) {
            if (line[i] == '\\') i += 2
            else if (line[i] == q) return i + 1
            else i++
        }
        return line.length
    }

    private fun code(line: CharSequence, state: Int, lang: Lang, emit: (Int, Tok) -> Unit): Int {
        val n = line.length
        var i = 0
        val block = lang.block
        if (state == BLOCK && block != null) {
            emit(0, Tok.COMMENT)
            val end = line.find(block.second, 0)
            if (end < 0) return BLOCK
            i = end + block.second.length
        } else if (state == TRIPLE_DQ || state == TRIPLE_SQ) {
            emit(0, Tok.STRING)
            val q = if (state == TRIPLE_DQ) "\"\"\"" else "'''"
            val end = line.find(q, 0)
            if (end < 0) return state
            i = end + 3
        } else if (state == TEMPLATE) {
            emit(0, Tok.STRING)
            var j = 0
            while (j < n && line[j] != '`') j += if (line[j] == '\\') 2 else 1
            if (j >= n) return TEMPLATE
            i = j + 1
        }
        val triple = lang == Lang.KOTLIN || lang == Lang.PYTHON || lang == Lang.GRADLE || lang == Lang.JAVA
        val js = lang == Lang.JAVASCRIPT || lang == Lang.TYPESCRIPT
        var firstWord = true
        while (i < n) {
            val c = line[i]
            val lc = lang.lineComment
            if (lc != null && line.at(i, lc) && (lc != "#" || lang == Lang.PYTHON || lang == Lang.SMALI || i == 0 || line[i - 1].isWhitespace())) {
                emit(i, Tok.COMMENT)
                return NORMAL
            }
            if (block != null && line.at(i, block.first)) {
                emit(i, Tok.COMMENT)
                val end = line.find(block.second, i + block.first.length)
                if (end < 0) return BLOCK
                i = end + block.second.length
                continue
            }
            if (triple && (line.at(i, "\"\"\"") || (lang == Lang.PYTHON && line.at(i, "'''")))) {
                emit(i, Tok.STRING)
                val q = line.subSequence(i, i + 3).toString()
                val end = line.find(q, i + 3)
                if (end < 0) return if (q == "\"\"\"") TRIPLE_DQ else TRIPLE_SQ
                i = end + 3
                continue
            }
            if (js && c == '`') {
                emit(i, Tok.STRING)
                var j = i + 1
                while (j < n && line[j] != '`') j += if (line[j] == '\\') 2 else 1
                if (j >= n) return TEMPLATE
                i = j + 1
                continue
            }
            if (c == '"' || c == '\'') {
                val end = quoted(line, i, c)
                var type = Tok.STRING
                if (lang == Lang.JSON) {
                    var k = end
                    while (k < n && line[k] == ' ') k++
                    if (k < n && line[k] == ':') type = Tok.ATTR
                }
                emit(i, type)
                i = end
                firstWord = false
                continue
            }
            if (c.isDigit()) {
                var j = i + 1
                while (j < n && (line[j].isLetterOrDigit() || line[j] == '.' || line[j] == '_')) j++
                emit(i, Tok.NUMBER)
                i = j
                continue
            }
            if (c == '@' && i + 1 < n && line[i + 1].isLetter()) {
                var j = i + 1
                while (j < n && (line[j].isLetterOrDigit() || line[j] == '_' || line[j] == '.')) j++
                emit(i, Tok.ANNOTATION)
                i = j
                continue
            }
            if (lang == Lang.SMALI && c == '.' && i + 1 < n && line[i + 1].isLetter()) {
                var j = i + 1
                while (j < n && (line[j].isLetter() || line[j] == '-' || line[j] == ' ' && false)) j++
                emit(i, Tok.KEYWORD)
                i = j
                continue
            }
            if (lang == Lang.SHELL && c == '$') {
                var j = i + 1
                while (j < n && (line[j].isLetterOrDigit() || line[j] == '_' || line[j] == '{' || line[j] == '}')) j++
                emit(i, Tok.ATTR)
                i = j
                continue
            }
            if (c.isLetter() || c == '_') {
                var j = i + 1
                while (j < n && (line[j].isLetterOrDigit() || line[j] == '_' || (line[j] == '-' && (lang == Lang.CSS || lang == Lang.YAML)))) j++
                val word = line.subSequence(i, j).toString()
                var k = j
                while (k < n && line[k] == ' ') k++
                val next = if (k < n) line[k] else ' '
                val type = when {
                    word in lang.keywords -> Tok.KEYWORD
                    lang == Lang.YAML && firstWord && next == ':' -> Tok.ATTR
                    lang == Lang.PROPERTIES && firstWord && next == '=' -> Tok.ATTR
                    lang == Lang.CSS && next == ':' -> Tok.ATTR
                    next == '(' -> Tok.FUNCTION
                    word[0].isUpperCase() -> Tok.TYPE
                    else -> Tok.TEXT
                }
                emit(i, type)
                firstWord = false
                i = j
                continue
            }
            if (c.isWhitespace()) {
                emit(i, Tok.TEXT)
            } else {
                emit(i, Tok.OPERATOR)
                if (c != '-') firstWord = false
            }
            i++
        }
        return NORMAL
    }

    private fun xml(line: CharSequence, state: Int, emit: (Int, Tok) -> Unit): Int {
        val n = line.length
        var i = 0
        var st = state
        while (i < n) {
            when (st) {
                BLOCK -> {
                    emit(i, Tok.COMMENT)
                    val end = line.find("-->", i)
                    if (end < 0) return BLOCK
                    i = end + 3
                    st = NORMAL
                }
                IN_TAG -> {
                    val c = line[i]
                    when {
                        c == '>' || line.at(i, "/>") || line.at(i, "?>") -> {
                            emit(i, Tok.TAG)
                            i += if (c == '>') 1 else 2
                            st = NORMAL
                        }
                        c == '"' || c == '\'' -> {
                            emit(i, Tok.STRING)
                            i = quoted(line, i, c)
                        }
                        c.isLetter() -> {
                            emit(i, Tok.ATTR)
                            i++
                            while (i < n && (line[i].isLetterOrDigit() || line[i] in ":_-.")) i++
                        }
                        else -> {
                            emit(i, Tok.OPERATOR)
                            i++
                        }
                    }
                }
                else -> {
                    if (line.at(i, "<!--")) {
                        emit(i, Tok.COMMENT)
                        st = BLOCK
                        i += 4
                    } else if (line[i] == '<') {
                        emit(i, Tok.TAG)
                        i++
                        while (i < n && (line[i].isLetterOrDigit() || line[i] in "/?!:_-.")) i++
                        st = IN_TAG
                    } else {
                        emit(i, Tok.TEXT)
                        i++
                    }
                }
            }
        }
        return st
    }

    private fun markdown(line: CharSequence, state: Int, emit: (Int, Tok) -> Unit): Int {
        val trimmed = line.toString().trimStart()
        if (trimmed.startsWith("```")) {
            emit(0, Tok.STRING)
            return if (state == FENCE) NORMAL else FENCE
        }
        if (state == FENCE) {
            emit(0, Tok.STRING)
            return FENCE
        }
        if (trimmed.startsWith("#")) {
            emit(0, Tok.HEADING)
            return NORMAL
        }
        if (trimmed.startsWith(">")) {
            emit(0, Tok.COMMENT)
            return NORMAL
        }
        var i = 0
        val n = line.length
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
            i = n - trimmed.length
            emit(i, Tok.KEYWORD)
            i += 2
        }
        while (i < n) {
            val c = line[i]
            if (c == '`') {
                emit(i, Tok.STRING)
                val end = line.find("`", i + 1)
                i = if (end < 0) n else end + 1
            } else if (c == '[') {
                emit(i, Tok.ATTR)
                val end = line.find(")", i)
                i = if (end < 0) i + 1 else end + 1
            } else if (line.at(i, "**")) {
                emit(i, Tok.TYPE)
                val end = line.find("**", i + 2)
                i = if (end < 0) i + 2 else end + 2
            } else {
                emit(i, Tok.TEXT)
                i++
            }
        }
        return NORMAL
    }
}
