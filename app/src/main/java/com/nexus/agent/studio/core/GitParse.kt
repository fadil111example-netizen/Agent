package com.nexus.agent.studio.core

data class GitFile(val path: String, val index: Char, val work: Char, val original: String? = null) {
    val conflicted get() = index == 'U' || work == 'U' || (index == 'A' && work == 'A') || (index == 'D' && work == 'D')
    val untracked get() = index == '?'
    val staged get() = !untracked && !conflicted && index != ' '
    val unstaged get() = untracked || conflicted || work != ' '
}

data class GitStatus(val branch: String, val upstream: String, val ahead: Int, val behind: Int, val files: List<GitFile>)

data class GitCommit(val hash: String, val author: String, val date: String, val subject: String, val refs: String)

object GitParse {
    private fun unquote(p: String): String =
        if (p.length >= 2 && p.startsWith("\"") && p.endsWith("\"")) {
            p.substring(1, p.length - 1).replace("\\\"", "\"").replace("\\t", "\t").replace("\\\\", "\\")
        } else p

    /** Keluaran `git status --porcelain=v1 -b`. */
    fun status(output: String): GitStatus {
        var branch = ""
        var upstream = ""
        var ahead = 0
        var behind = 0
        val files = mutableListOf<GitFile>()
        for (line in output.lines()) {
            if (line.startsWith("## ")) {
                val body = line.removePrefix("## ")
                val head = body.substringBefore(" [")
                branch = head.substringBefore("...").removePrefix("No commits yet on ")
                upstream = if ("..." in head) head.substringAfter("...") else ""
                ahead = Regex("ahead (\\d+)").find(body)?.groupValues?.get(1)?.toInt() ?: 0
                behind = Regex("behind (\\d+)").find(body)?.groupValues?.get(1)?.toInt() ?: 0
            } else if (line.length > 3 && line[2] == ' ') {
                var path = line.substring(3)
                var original: String? = null
                if ((line[0] == 'R' || line[0] == 'C') && " -> " in path) {
                    original = unquote(path.substringBefore(" -> "))
                    path = path.substringAfter(" -> ")
                }
                files += GitFile(unquote(path), line[0], line[1], original)
            }
        }
        return GitStatus(branch, upstream, ahead, behind, files)
    }

    const val LOG_FORMAT = "%h%x1f%an%x1f%ar%x1f%s%x1f%D"

    fun log(output: String): List<GitCommit> = output.lines().mapNotNull { line ->
        val p = line.split('\u001f')
        if (p.size < 5) null else GitCommit(p[0], p[1], p[2], p[3], p[4])
    }

    fun hasConflictMarkers(text: String) = text.lineSequence().any { it.startsWith("<<<<<<< ") }

    /** Selesaikan semua penanda konflik: "ours", "theirs", atau "both". */
    fun resolveConflicts(text: String, take: String): String {
        val out = mutableListOf<String>()
        var mode = 0 // 0 biasa, 1 milik kita, 2 dasar (diff3), 3 milik mereka
        for (line in text.split('\n')) {
            when {
                mode == 0 && line.startsWith("<<<<<<<") -> mode = 1
                mode == 1 && line.startsWith("|||||||") -> mode = 2
                (mode == 1 || mode == 2) && line.startsWith("=======") -> mode = 3
                mode == 3 && line.startsWith(">>>>>>>") -> mode = 0
                else -> if (mode == 0 || (mode == 1 && take != "theirs") || (mode == 3 && take != "ours")) out += line
            }
        }
        return out.joinToString("\n")
    }

    private val branchName = Regex("[A-Za-z0-9._/-]+")

    fun validBranch(name: String) =
        branchName.matches(name) && !name.startsWith("-") && !name.startsWith("/") && !name.endsWith("/") &&
            !name.endsWith(".lock") && ".." !in name && !name.endsWith(".")

    /** Hapus kredensial dari teks yang akan ditampilkan. */
    fun redact(text: String, token: String?): String {
        var t = text
        if (!token.isNullOrBlank()) t = t.replace(token, "***")
        t = t.replace(Regex("(https?://)[^/@\\s]+@"), "$1***@")
        return t.replace(Regex("\\b(gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})\\b"), "***")
    }
}
