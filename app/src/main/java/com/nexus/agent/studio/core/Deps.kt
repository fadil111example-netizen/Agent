package com.nexus.agent.studio.core

data class Coordinate(val group: String, val artifact: String, val version: String) {
    override fun toString() = if (version.isEmpty()) "$group:$artifact" else "$group:$artifact:$version"

    companion object {
        private val part = Regex("[A-Za-z0-9_.\\-]+")

        fun parse(text: String): Coordinate? {
            val p = text.trim().split(':')
            if (p.size !in 2..3 || p.any { !part.matches(it) }) return null
            return Coordinate(p[0], p[1], p.getOrElse(2) { "" })
        }
    }
}

object Deps {
    private val declared = Regex("[\"']([A-Za-z0-9_.\\-]+):([A-Za-z0-9_.\\-]+):([A-Za-z0-9_.\\-+]+)[\"']")

    fun declared(gradle: String): List<Coordinate> =
        declared.findAll(gradle).map { Coordinate(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }.distinct().toList()

    /** Sisipkan satu baris di blok `dependencies { }` tingkat atas. */
    fun insertLine(gradle: String, statement: String): String {
        var depth = 0
        var i = 0
        var open = -1
        var blockDepth = -1
        val lines = gradle.split('\n').toMutableList()
        while (i < lines.size) {
            val code = lines[i].substringBefore("//")
            if (open < 0 && depth == 0 && Regex("^\\s*dependencies\\s*\\{").containsMatchIn(code)) {
                if ('}' in code.substringAfter('{')) {
                    lines[i] = code.substringBefore('{') + "{\n    $statement\n}"
                    return lines.joinToString("\n")
                }
                open = i
                blockDepth = depth
            }
            depth += code.count { it == '{' } - code.count { it == '}' }
            if (open >= 0 && i > open && depth == blockDepth) {
                lines.add(i, "    $statement")
                return lines.joinToString("\n")
            }
            i++
        }
        return gradle.trimEnd() + "\n\ndependencies {\n    $statement\n}\n"
    }

    fun add(gradle: String, c: Coordinate, configuration: String, kts: Boolean): String {
        require(gradle.let { g -> declared(g).none { it.group == c.group && it.artifact == c.artifact } }) {
            "${c.group}:${c.artifact} sudah ada"
        }
        val line = if (kts) "$configuration(\"$c\")" else "$configuration '$c'"
        return insertLine(gradle, line)
    }

    fun alias(c: Coordinate): String = c.artifact.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    /** Tambah pustaka ke version catalog; mengembalikan (toml baru, accessor "libs.x.y"). */
    fun addToCatalog(toml: String, c: Coordinate): Pair<String, String> {
        require(c.version.isNotEmpty()) { "Versi wajib untuk version catalog" }
        val name = alias(c)
        require(!Regex("(?m)^\\s*${Regex.escape(name)}\\s*=").containsMatchIn(section(toml, "libraries"))) { "Alias $name sudah ada di catalog" }
        var out = addToSection(toml, "versions", "$name = \"${c.version}\"")
        out = addToSection(out, "libraries", "$name = { group = \"${c.group}\", name = \"${c.artifact}\", version.ref = \"$name\" }")
        return out to "libs." + name.replace('-', '.')
    }

    private fun section(toml: String, name: String): String {
        val start = Regex("(?m)^\\[$name]\\s*$").find(toml) ?: return ""
        val rest = toml.substring(start.range.last + 1)
        val next = Regex("(?m)^\\[").find(rest)
        return if (next == null) rest else rest.substring(0, next.range.first)
    }

    private fun addToSection(toml: String, name: String, line: String): String {
        val start = Regex("(?m)^\\[$name]\\s*$").find(toml)
            ?: return toml.trimEnd() + "\n\n[$name]\n$line\n"
        val rest = toml.substring(start.range.last + 1)
        val next = Regex("(?m)^\\[").find(rest)
        val end = if (next == null) toml.length else start.range.last + 1 + next.range.first
        val head = toml.substring(0, end).trimEnd()
        val tail = toml.substring(end)
        return head + "\n" + line + "\n" + if (tail.isEmpty()) "" else "\n$tail"
    }

    private fun parts(v: String) = v.split('.', '-', '+').map { it.toIntOrNull() ?: -1 }

    /** >0 bila a lebih baru dari b. Versi pra-rilis dianggap lebih lama dari rilis. */
    fun compareVersions(a: String, b: String): Int {
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }
            val q = y.getOrElse(i) { 0 }
            if (p != q) return p.compareTo(q)
        }
        return 0
    }

    fun isStable(v: String) = !Regex("(?i)(alpha|beta|rc|snapshot|dev|preview|-m\\d)").containsMatchIn(v)
}
