package com.nexus.agent.studio.core

/** Satu blok perubahan: baris [aStart, aStart+removed.size) di lama diganti [added]. */
data class Hunk(val aStart: Int, val removed: List<String>, val bStart: Int, val added: List<String>)

data class DiffLine(val kind: Char, val text: String, val aLine: Int, val bLine: Int)

object Diff {
    private const val MAX_CELLS = 4_000_000L

    fun lines(text: String): List<String> = if (text.isEmpty()) emptyList() else text.split('\n')

    fun hunks(old: String, new: String): List<Hunk> {
        val a = lines(old)
        val b = lines(new)
        var head = 0
        while (head < a.size && head < b.size && a[head] == b[head]) head++
        var tail = 0
        while (tail < a.size - head && tail < b.size - head && a[a.size - 1 - tail] == b[b.size - 1 - tail]) tail++
        val am = a.subList(head, a.size - tail)
        val bm = b.subList(head, b.size - tail)
        if (am.isEmpty() && bm.isEmpty()) return emptyList()
        if (am.isEmpty() || bm.isEmpty() || am.size.toLong() * bm.size > MAX_CELLS) {
            return listOf(Hunk(head, am.toList(), head, bm.toList()))
        }
        // LCS dinamis pada bagian tengah saja.
        val n = am.size
        val m = bm.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            dp[i][j] = if (am[i] == bm[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        }
        val out = mutableListOf<Hunk>()
        var i = 0
        var j = 0
        var si = -1
        var sj = -1
        fun flush() {
            if (si >= 0) {
                out += Hunk(head + si, am.subList(si, i).toList(), head + sj, bm.subList(sj, j).toList())
                si = -1
            }
        }
        while (i < n || j < m) {
            if (i < n && j < m && am[i] == bm[j]) {
                flush()
                i++
                j++
            } else {
                if (si < 0) {
                    si = i
                    sj = j
                }
                if (j >= m || (i < n && dp[i + 1][j] >= dp[i][j + 1])) i++ else j++
            }
        }
        flush()
        return out
    }

    /** Terapkan hanya blok yang diterima; blok lain tetap seperti versi lama. */
    fun apply(old: String, hunks: List<Hunk>, accepted: Set<Int>): String {
        val a = lines(old)
        val out = ArrayList<String>(a.size)
        var pos = 0
        hunks.forEachIndexed { index, h ->
            while (pos < h.aStart) out.add(a[pos++])
            if (index in accepted) out.addAll(h.added) else out.addAll(h.removed)
            pos += h.removed.size
        }
        while (pos < a.size) out.add(a[pos++])
        return out.joinToString("\n")
    }

    /** Tampilan diff dengan beberapa baris konteks. */
    fun view(old: String, hunk: Hunk, context: Int = 2): List<DiffLine> {
        val a = lines(old)
        val out = mutableListOf<DiffLine>()
        val from = (hunk.aStart - context).coerceAtLeast(0)
        val shift = hunk.bStart - hunk.aStart
        for (i in from until hunk.aStart) out += DiffLine(' ', a[i], i + 1, i + 1 + shift)
        hunk.removed.forEachIndexed { i, l -> out += DiffLine('-', l, hunk.aStart + i + 1, 0) }
        hunk.added.forEachIndexed { i, l -> out += DiffLine('+', l, 0, hunk.bStart + i + 1) }
        val end = hunk.aStart + hunk.removed.size
        val shiftAfter = hunk.bStart + hunk.added.size - end
        for (i in end until minOf(a.size, end + context)) out += DiffLine(' ', a[i], i + 1, i + 1 + shiftAfter)
        return out
    }
}
