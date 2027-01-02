package com.nexus.agent.studio.core

import java.io.File

data class SearchOptions(val regex: Boolean = false, val matchCase: Boolean = false, val wholeWord: Boolean = false)

data class SearchHit(val file: File, val line: Int, val column: Int, val length: Int, val text: String)

data class FileChange(val file: File, val before: String, val after: String, val count: Int)

object Search {
    val skipDirs = setOf("build", ".gradle", ".git", ".cxx", "node_modules", ".nexus-out", ".idea", ".nexus-trash")

    /** null bila regex tidak sah atau kueri kosong. */
    fun pattern(query: String, o: SearchOptions): Regex? {
        if (query.isEmpty()) return null
        var p = if (o.regex) query else Regex.escape(query)
        if (o.wholeWord) p = "(?<![\\p{L}\\p{N}_])(?:$p)(?![\\p{L}\\p{N}_])"
        val flags = mutableSetOf(RegexOption.MULTILINE)
        if (!o.matchCase) flags += RegexOption.IGNORE_CASE
        return runCatching { Regex(p, flags) }.getOrNull()
    }

    fun matches(text: CharSequence, regex: Regex, limit: Int = 5000): List<IntRange> =
        regex.findAll(text).filter { !it.range.isEmpty() }.take(limit).map { it.range }.toList()

    /** Ganti semua; pada mode regex "$1" merujuk grup, selain itu teks dipakai apa adanya. */
    fun replaceAll(text: String, regex: Regex, replacement: String, o: SearchOptions): Pair<String, Int> {
        var count = 0
        val literal = if (o.regex) replacement else Regex.escapeReplacement(replacement)
        val out = runCatching {
            val m = regex.toPattern().matcher(text)
            val sb = StringBuffer()
            while (m.find()) {
                if (m.start() == m.end()) continue
                count++
                m.appendReplacement(sb, literal)
            }
            m.appendTail(sb)
            sb.toString()
        }.getOrElse { throw IllegalArgumentException("Teks pengganti tidak sah: ${it.message}") }
        return out to count
    }

    fun projectFiles(root: File, maxBytes: Long = 1_000_000, showHidden: Boolean = true): Sequence<File> =
        root.walkTopDown()
            .onEnter { it == root || (it.name !in skipDirs && (showHidden || !it.name.startsWith("."))) && !isLink(it) }
            .filter { it.isFile && it.length() <= maxBytes && !isBinaryName(it.name) && !it.name.endsWith(".nxtmp") }

    private fun isLink(f: File): Boolean = runCatching {
        val parent = f.parentFile?.canonicalFile ?: return false
        File(parent, f.name).let { it.canonicalFile != it.absoluteFile }
    }.getOrDefault(false)

    private val binary = setOf(
        "png", "jpg", "jpeg", "webp", "gif", "apk", "jar", "aar", "dex", "so", "zip", "gz", "jks", "keystore",
        "class", "o", "a", "ttf", "otf", "mp3", "mp4", "pdf", "bin", "arsc",
    )

    fun isBinaryName(name: String) = name.substringAfterLast('.', "").lowercase() in binary

    fun project(root: File, regex: Regex, limit: Int = 500, cancelled: () -> Boolean = { false }): List<SearchHit> {
        val hits = mutableListOf<SearchHit>()
        for (f in projectFiles(root)) {
            if (hits.size >= limit || cancelled()) break
            runCatching {
                f.useLines { lines ->
                    var n = 0
                    for (line in lines) {
                        n++
                        if (line.length > 5000) continue
                        val m = regex.find(line) ?: continue
                        if (m.range.isEmpty()) continue
                        hits += SearchHit(f, n, m.range.first, m.range.last - m.range.first + 1, line.trim().take(160))
                        if (hits.size >= limit) break
                    }
                }
            }
        }
        return hits
    }

    fun previewReplace(root: File, regex: Regex, replacement: String, o: SearchOptions, cancelled: () -> Boolean = { false }): List<FileChange> {
        val out = mutableListOf<FileChange>()
        for (f in projectFiles(root)) {
            if (cancelled() || out.size >= 300) break
            val text = runCatching { f.readText() }.getOrNull() ?: continue
            if (text.contains('\u0000') || text.contains('\uFFFD')) continue
            val (after, count) = replaceAll(text, regex, replacement, o)
            if (count > 0 && after != text) out += FileChange(f, text, after, count)
        }
        return out
    }
}

object Fuzzy {
    /** Skor kecocokan subsekuens; null bila tidak cocok. Makin besar makin baik. */
    fun score(query: String, candidate: String): Int? {
        if (query.isEmpty()) return 0
        var qi = 0
        var score = 0
        var streak = 0
        val nameStart = candidate.lastIndexOf('/') + 1
        for (i in candidate.indices) {
            if (qi >= query.length) break
            val c = candidate[i]
            if (c.equals(query[qi], ignoreCase = true)) {
                streak++
                score += 1 + streak * 3
                if (i == nameStart) score += 15
                if (i >= nameStart) score += 4
                if (i == 0 || candidate[i - 1] in "/_-. " || (c.isUpperCase() && candidate[i - 1].isLowerCase())) score += 8
                qi++
            } else streak = 0
        }
        return if (qi == query.length) score - candidate.length / 10 else null
    }

    fun <T> rank(query: String, items: List<T>, limit: Int = 60, key: (T) -> String): List<T> =
        items.mapNotNull { item -> score(query.trim(), key(item))?.let { item to it } }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
}
