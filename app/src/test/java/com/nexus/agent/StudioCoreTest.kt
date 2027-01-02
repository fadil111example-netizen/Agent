package com.nexus.agent

import com.nexus.agent.agent.AgentTool
import com.nexus.agent.agent.Permissions
import com.nexus.agent.agent.objSchema
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Checkpoint
import com.nexus.agent.studio.ProblemParser
import com.nexus.agent.studio.core.CodeOps
import com.nexus.agent.studio.core.Coordinate
import com.nexus.agent.studio.core.Deps
import com.nexus.agent.studio.core.Diff
import com.nexus.agent.studio.core.DraftStore
import com.nexus.agent.studio.core.Fuzzy
import com.nexus.agent.studio.core.GitParse
import com.nexus.agent.studio.core.Lang
import com.nexus.agent.studio.core.Lexer
import com.nexus.agent.studio.core.Paths
import com.nexus.agent.studio.core.SaveOutcome
import com.nexus.agent.studio.core.Search
import com.nexus.agent.studio.core.SearchOptions
import com.nexus.agent.studio.core.TextDocument
import com.nexus.agent.studio.core.Tok
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class StudioCoreTest {
    private fun temp() = Files.createTempDirectory("nx").toFile()

    // Bug 1: simpan tidak boleh menimpa perubahan dari luar (agen AI).
    @Test
    fun saveDetectsExternalChange() {
        val f = File(temp(), "A.kt").apply { writeText("satu\r\ndua\r\n") }
        val doc = TextDocument.open(f).getOrThrow()
        assertEquals("satu\ndua\n", doc.text)
        f.writeText("dari agen\r\n")
        val r = doc.save("punya saya\n")
        assertTrue(r is SaveOutcome.Conflict)
        assertEquals("dari agen\n", (r as SaveOutcome.Conflict).diskText)
        assertEquals("dari agen\r\n", f.readText())
        assertTrue(doc.save("punya saya\n", force = true) is SaveOutcome.Saved)
        assertEquals("punya saya\r\n", f.readText())
        // Perubahan luar yang isinya sama bukan konflik.
        f.writeText("sama\r\n")
        assertTrue(doc.save("sama\n") is SaveOutcome.Saved)
    }

    // Draf lama tidak boleh menimpa versi disk yang lebih baru tanpa konfirmasi.
    @Test
    fun staleDraftBaseIsConflict() {
        val f = File(temp(), "A.kt").apply { writeText("baru") }
        f.setLastModified(System.currentTimeMillis() - 60_000)
        val doc = TextDocument.open(f).getOrThrow()
        doc.rebase("hash-lama")
        assertTrue(doc.save("draf") is SaveOutcome.Conflict)
        assertEquals("baru", f.readText())
    }

    // Bug 5: program yang meminta input dikenali.
    @Test
    fun detectsProgramsWaitingForInput() {
        listOf("val x = readLine()", "readln()", "Scanner(System.`in`)", "new Scanner(System.in)", "n = input(\"?\")", "std::cin >> x")
            .forEach { assertTrue(it, CodeOps.needsInput(it)) }
        assertFalse(CodeOps.needsInput("val input = userInput(); println(input)"))
    }

    // Bug 3: draf bertahan setelah proses mati.
    @Test
    fun draftsRoundTrip() {
        val store = DraftStore(temp())
        store.write("/p/A.kt", "hash", "baris 1\nbaris 2")
        val d = DraftStore(temp()).read("/p/A.kt")
        assertEquals(null, d)
        assertEquals("baris 1\nbaris 2", store.read("/p/A.kt")!!.text)
        store.delete("/p/A.kt")
        assertEquals(null, store.read("/p/A.kt"))
    }

    // Bug 6 & 8: ganti nama memindahkan path, dan path traversal ditolak.
    @Test
    fun pathsRemapAndTraversal() {
        assertEquals("/p/baru/x.kt", Paths.remap("/p/lama/x.kt", "/p/lama", "/p/baru"))
        assertEquals("/p/lama2/x.kt", Paths.remap("/p/lama2/x.kt", "/p/lama", "/p/baru"))
        val root = temp()
        assertTrue(Paths.inside(root, File(root, "a/b")))
        assertFalse(Paths.inside(root, File(root, "../x")))
        assertFalse(Paths.inside(root, File(root.path + "-lain/x")))
        assertTrue(runCatching { Paths.resolve(root, "../../etc/passwd") }.isFailure)
    }

    @Test
    fun diffAcceptsPerHunk() {
        val old = "a\nb\nc\nd\ne\nf"
        val new = "a\nB\nc\nd\ne\nf\ng"
        val h = Diff.hunks(old, new)
        assertEquals(2, h.size)
        assertEquals(new, Diff.apply(old, h, setOf(0, 1)))
        assertEquals(old, Diff.apply(old, h, emptySet()))
        assertEquals("a\nB\nc\nd\ne\nf", Diff.apply(old, h, setOf(0)))
        assertTrue(Diff.hunks(old, old).isEmpty())
    }

    @Test
    fun checkpointReviewAndRollback() {
        val root = temp()
        val a = File(root, "a.txt").apply { writeText("1\n2\n3") }
        val gone = File(root, "hapus.txt").apply { writeText("isi") }
        val c = Checkpoint(root, File(temp(), "cp"))
        c.create()
        a.writeText("1\ndua\n3")
        gone.delete()
        val added = File(root, "baru.txt").apply { writeText("x") }
        assertEquals(listOf("a.txt", "baru.txt", "hapus.txt"), c.changes().map { it.path })
        assertEquals(3, c.rollback())
        assertEquals("1\n2\n3", a.readText())
        assertEquals("isi", gone.readText())
        assertFalse(added.exists())
    }

    // Rollback tidak boleh menghapus berkas lama yang tidak ikut disalin (besar/biner).
    @Test
    fun checkpointKeepsSkippedFilesAndForgetsReviewed() {
        val root = temp()
        val big = File(root, "besar.txt").apply { writeText("x".repeat(700_000)) }
        val a = File(root, "a.txt").apply { writeText("1\n2\n3\n4\n5") }
        val c = Checkpoint(root, File(temp(), "cp"))
        c.create()
        big.writeText("kecil")
        a.writeText("satu\n2\n3\n4\nlima")
        val changes = c.changes()
        assertEquals(listOf("a.txt"), changes.map { it.path })
        c.apply(changes[0], setOf(0))
        assertEquals("satu\n2\n3\n4\n5", a.readText())
        assertTrue(c.changes().isEmpty())
        c.rollback()
        assertTrue(big.isFile)
    }

    @Test
    fun searchRegexWordAndReplace() {
        val text = "val x = xx + x1; X"
        val word = Search.pattern("x", SearchOptions(wholeWord = true))!!
        assertEquals(2, Search.matches(text, word).size)
        val exact = SearchOptions(matchCase = true, wholeWord = true)
        assertEquals(1, Search.matches(text, Search.pattern("x", exact)!!).size)
        val re = SearchOptions(regex = true)
        assertEquals("b-a" to 1, Search.replaceAll("a-b", Search.pattern("(a)-(b)", re)!!, "$2-$1", re))
        val literal = SearchOptions()
        assertEquals("$1\\" to 1, Search.replaceAll("z", Search.pattern("z", literal)!!, "$1\\", literal))
        assertEquals(null, Search.pattern("(", re))
        assertTrue(Fuzzy.score("ma", "src/MainActivity.kt")!! > Fuzzy.score("ma", "src/format.txt")!!)
    }

    @Test
    fun lexerHandlesAllLanguagesAndMultilineState() {
        val sample = "/* a \"b <x y='1'> # c ``` \"\"\" \\"
        Lang.entries.forEach { lang -> (0..6).forEach { Lexer.tokenize(sample, it, lang) } }
        val (_, state) = Lexer.tokenize("val a = 1 /* mulai", Lexer.NORMAL, Lang.KOTLIN)
        assertEquals(Lexer.BLOCK, state)
        val (tokens, end) = Lexer.tokenize("selesai */ fun f()", state, Lang.KOTLIN)
        assertEquals(Lexer.NORMAL, end)
        assertTrue(tokens.any { it.type == Tok.KEYWORD })
        assertEquals(Lang.KOTLIN, Lang.of("build.gradle.kts"))
    }

    @Test
    fun lexerTenThousandLinesIsFast() {
        val line = "    val nama: String = fungsi(1, \"teks\") // komentar"
        val start = System.nanoTime()
        var state = 0
        repeat(10_000) { state = Lexer.tokenize(line, state, Lang.KOTLIN).second }
        assertTrue((System.nanoTime() - start) / 1_000_000 < 3000)
    }

    @Test
    fun commentToggleAndOutline() {
        val code = listOf("    a()", "", "    b()")
        val commented = CodeOps.toggleComment(code, Lang.KOTLIN)
        assertEquals(listOf("    // a()", "", "    // b()"), commented)
        assertEquals(code, CodeOps.toggleComment(commented, Lang.KOTLIN))
        assertEquals(listOf("<!-- <a/> -->"), CodeOps.toggleComment(listOf("<a/>"), Lang.XML))
        val names = CodeOps.outline("class A {\n    suspend fun muat() {}\n}\ndata class B(val x: Int)", Lang.KOTLIN).map { it.name }
        assertEquals(listOf("A", "muat", "B"), names)
        assertEquals(listOf("K", "f"), CodeOps.outline("class K:\n    def f(self):\n        pass", Lang.PYTHON).map { it.name })
    }

    @Test
    fun parsesManyToolchains() {
        val p = ProblemParser.parse(
            listOf(
                "CMake Error at CMakeLists.txt:7 (add_library):",
                "  Cannot find source file",
                "Traceback (most recent call last):",
                "  File \"/p/main.py\", line 4, in <module>",
                "NameError: name 'x' is not defined",
                "/p/index.js:2",
                "SyntaxError: Unexpected token",
                "* Where:",
                "Build file '/p/app/build.gradle.kts' line: 9",
                "* What went wrong:",
                "Script compilation error",
                "/p/a.cpp:3:5: error: use of undeclared identifier",
            ),
            "/p",
        )
        assertEquals(setOf(7, 4, 2, 9, 3), p.map { it.line }.toSet())
        assertTrue(p.any { it.file == "/p/CMakeLists.txt" })
    }

    @Test
    fun gitParsingAndRedaction() {
        val s = GitParse.status("## main...origin/main [ahead 1, behind 2]\nM  a.kt\n M b.kt\n?? c d.kt\nUU e.kt\nR  f -> g")
        assertEquals("main", s.branch)
        assertEquals(1 to 2, s.ahead to s.behind)
        assertTrue(s.files[0].staged && s.files[1].unstaged && s.files[2].untracked && s.files[3].conflicted)
        assertEquals("g", s.files[4].path)
        val conflict = "a\n<<<<<<< HEAD\nmine\n=======\ntheirs\n>>>>>>> x\nz"
        assertEquals("a\nmine\nz", GitParse.resolveConflicts(conflict, "ours"))
        assertEquals("a\ntheirs\nz", GitParse.resolveConflicts(conflict, "theirs"))
        assertFalse(GitParse.validBranch("-x"))
        val token = "ghp_" + "a".repeat(36)
        assertFalse(GitParse.redact("fatal https://u:$token@github.com/x $token", null).contains(token))
    }

    @Test
    fun dependencyEditing() {
        val gradle = "plugins { }\n\ndependencies {\n    implementation(\"a:b:1.0\")\n}\n"
        val out = Deps.add(gradle, Coordinate("c", "d", "2.0"), "implementation", true)
        assertTrue(out.contains("    implementation(\"c:d:2.0\")\n}"))
        assertTrue(runCatching { Deps.add(out, Coordinate("c", "d", "3.0"), "api", true) }.isFailure)
        val (toml, accessor) = Deps.addToCatalog("[versions]\nx = \"1\"\n\n[libraries]\n\n[plugins]\n", Coordinate("g.h", "my-lib", "1.2"))
        assertEquals("libs.my.lib", accessor)
        assertTrue(toml.indexOf("my-lib = {") in toml.indexOf("[libraries]")..toml.indexOf("[plugins]"))
        assertTrue(Deps.compareVersions("1.10.0", "1.9.9") > 0)
        assertFalse(Deps.isStable("2.0.0-alpha01"))
    }

    @Test
    fun buildActionsAndRiskyCommands() {
        assertTrue(Builder.validAction("task::app:assembleDebug"))
        assertFalse(Builder.validAction("task:--init-script"))
        assertFalse(Builder.validAction("task:a; rm -rf /"))
        val shell = AgentTool("linux_exec", "t", "d", objSchema(emptyMap()), "builtin", false, "shell", 1) { "" }
        assertTrue(Permissions.isRisky(shell, "{\"command\":\"rm -rf build\"}"))
        assertTrue(Permissions.isRisky(shell, "{\"command\":\"git push --force\"}"))
        assertFalse(Permissions.isRisky(shell, "{\"command\":\"ls -la\"}"))
    }
}
