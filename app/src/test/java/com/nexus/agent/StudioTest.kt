package com.nexus.agent

import com.nexus.agent.studio.AxmlDecoder
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.DexReader
import com.nexus.agent.studio.Studio
import com.nexus.agent.ui.studio.DarkCode
import com.nexus.agent.ui.studio.Lang
import com.nexus.agent.ui.studio.highlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
