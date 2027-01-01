package com.nexus.agent

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.nexus.agent.studio.AxmlDecoder
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.DexReader
import com.nexus.agent.studio.Studio
import com.nexus.agent.ui.studio.DarkCode
import com.nexus.agent.ui.studio.EditorDocument
import com.nexus.agent.ui.studio.Lang
import com.nexus.agent.ui.studio.highlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class StudioTest {
    /** Diisi dengan -Dnx.apk=/path/app.apk; dilewati bila tidak ada. */
    @Test
    fun parsersReadRealApk() {
        val path = System.getenv("NX_TEST_APK") ?: return
        ZipFile(path).use { z ->
            val xml = AxmlDecoder.decode(z.getInputStream(z.getEntry("AndroidManifest.xml")).readBytes())
            assertTrue(xml, xml.contains("package=\"com.nexus.agent\""))
            assertTrue(xml.contains("android:name=\"android.permission.INTERNET\""))
            assertTrue(xml.trimEnd().endsWith("</manifest>"))
            val classes = z.entries().asSequence().filter { it.name.matches(Regex("classes\\d*\\.dex")) }
                .flatMap { DexReader.classNames(z.getInputStream(it).readBytes()) }.toList()
            assertTrue(classes.contains("com.nexus.agent.MainActivity"))
        }
    }

    @Test
    fun parsesCompilerErrors() {
        val p = Builder.parseProblems(
            listOf(
                "e: file:///sdcard/P/app/src/main/java/a/Main.kt:12:5 Unresolved reference 'x'.",
                "/sdcard/P/app/src/main/java/a/Main.java:7: error: ';' expected",
                "ERROR: /sdcard/P/app/src/main/res/layout/a.xml:3: AAPT: error: bad",
                "BUILD FAILED in 3s",
            ),
        )
        assertEquals(listOf(12, 7, 3), p.map { it.line })
        assertTrue(p.none { it.warning })
    }

    @Test
    fun editorKeepsContentAndCrlf() {
        val f = File.createTempFile("nexus", ".kt").apply { writeText("fun a() {\r\n}\r\n") }
        val doc = EditorDocument.open(f).getOrThrow()
        doc.edit(TextFieldValue("fun a() {\n\n}\n", TextRange(10)))
        assertEquals("fun a() {\n    \n}\n", doc.value.text)
        doc.undo()
        assertEquals("fun a() {\n}\n", doc.value.text)
        doc.redo()
        assertEquals(1, doc.replaceAll("fun a", "fun b"))
        doc.save().getOrThrow()
        assertEquals("fun b() {\r\n    \r\n}\r\n", f.readText())
    }

    @Test
    fun editorPagesLargeFiles() {
        val original = (1..2000).joinToString("\n") { "line $it" }
        val f = File.createTempFile("nexus", ".txt").apply { writeText(original) }
        val doc = EditorDocument.open(f).getOrThrow()
        assertEquals(3, doc.pageCount)
        doc.goToLine(1500)
        assertEquals("line 1500", doc.value.text.substring(doc.value.selection.min, doc.value.selection.max))
        assertTrue(doc.find("line 10"))
        doc.goToPage(1)
        doc.edit(TextFieldValue("X\n" + doc.value.text))
        doc.save().getOrThrow()
        val lines = f.readText().split('\n')
        assertEquals(2001, lines.size)
        assertEquals("X", lines[700])
        assertEquals("line 2000", lines.last())
    }

    @Test
    fun highlighterNeverCrashes() {
        Lang.entries.forEach { highlight("/* a\n\"b\n<x y=\"1\"> .method v0 :L0 # c", it, DarkCode) }
        highlight("/*" + "a*".repeat(20_000), Lang.KOTLIN, DarkCode)
        highlight("\"" + "\\a".repeat(20_000), Lang.KOTLIN, DarkCode)
    }

    @Test
    fun names() {
        assertEquals("My-App", Studio.safeName("  My App!/ "))
        assertTrue(Studio.validPackage("com.contoh.app"))
        assertTrue(!Studio.validPackage("com.new.app") && !Studio.validPackage("app"))
    }
}
