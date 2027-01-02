package com.nexus.agent

import com.nexus.agent.studio.BuildTreeParser
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.TaskNode
import com.nexus.agent.studio.sync.AndroidTree
import com.nexus.agent.studio.sync.GradleFiles
import com.nexus.agent.studio.sync.ModelParser
import com.nexus.agent.studio.sync.SyncDiagnoser
import com.nexus.agent.studio.sync.SyncFix
import com.nexus.agent.studio.sync.SyncProgress
import com.nexus.agent.studio.sync.SyncProgressParser
import com.nexus.agent.studio.sync.SyncStage
import com.nexus.agent.studio.template.TemplateGenerator
import com.nexus.agent.studio.template.TemplateSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StudioSyncTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val appJson = """
        {"path":":app","name":"app","dir":"app","type":"app","gradleVersion":"8.9","namespace":null,
         "compileSdk":34,"minSdk":24,"targetSdk":34,"buildTypes":["debug","release"],"flavors":["free"],
         "variants":[
           {"name":"freeRelease","buildType":"release","flavor":"free","assembleTask":":app:assembleFreeRelease","outputDir":"free/release"},
           {"name":"freeDebug","buildType":"debug","flavor":"free","applicationId":"a.b","assembleTask":":app:assembleFreeDebug","outputDir":"free/debug"}],
         "dependencies":[{"configuration":"implementation","group":"g","name":"n","version":"","resolved":"1.2","project":""}],
         "unresolved":[],"tasks":["assemble"],"fieldBaru":1}
    """

    @Test
    fun modelParserReadsModulesAndPrefersDebug() {
        val model = ModelParser.parse(listOf("""{"path":":","name":"x","type":"other"}""", appJson, "bukan json"))!!
        assertEquals(2, model.modules.size)
        val app = model.module(null)!!
        assertEquals(":app", app.path)
        assertEquals("", app.namespace)
        assertEquals("freeDebug", model.variant(app, null)!!.name)
        assertEquals("freeRelease", model.variant(app, "freeRelease")!!.name)
        assertEquals("1.2", app.dependencies.single().effectiveVersion)
        assertNull(ModelParser.parse(listOf("{{")))
    }

    @Test
    fun progressAdvancesButNeverGoesBack() {
        var p = SyncProgress()
        listOf(
            "##SYNC prepare|Menyalin", "##SYNC gradle|gradle-8.9-bin.zip", "##SYNC config|:app",
            "##SYNC file|core-1.0.aar", "##SYNC resolve|:app debugRuntimeClasspath", "> Configure project :lib",
        ).forEach { p = SyncProgressParser.apply(p, it) }
        assertEquals(SyncStage.RESOLVE, p.stage)
        assertEquals("core-1.0.aar", p.file)
        assertEquals(1, p.downloaded)
        p = SyncProgressParser.apply(p, "Downloading https://example.com/a/b.jar")
        assertEquals("b.jar", p.file)
        assertFalse(SyncProgressParser.visible("##SYNC file|x.jar"))
    }

    @Test
    fun diagnosisPicksTheRightFix() {
        fun fix(line: String) = SyncDiagnoser.diagnose(listOf("* What went wrong:", line))
        val old = fix("Minimum supported Gradle version is 8.7. Current version is 8.4.")
        assertEquals(SyncFix.SET_GRADLE_VERSION, old.fix)
        assertEquals("8.7", old.argument)
        assertEquals(SyncFix.INSTALL_SDK, fix("Failed to find target with hash string 'android-35' in: /opt/sdk").fix)
        assertEquals("Memori habis", fix("java.lang.OutOfMemoryError: Java heap space").title)
        assertEquals("Tidak ada koneksi", fix("java.net.UnknownHostException: dl.google.com").title)
        assertEquals(SyncFix.INSTALL_NDK, fix("GAGAL: proyek ini butuh NDK (Studio)").fix)
        val script = fix("Build file '/p/app/build.gradle.kts' line: 7")
        assertEquals(SyncFix.OPEN_FILE, script.fix)
        assertEquals(7, script.line)
    }

    @Test
    fun gradleHashChangesOnlyWithGradleFiles() {
        val root = tmp.newFolder("p")
        File(root, "settings.gradle.kts").writeText("include(\":app\")")
        File(root, "app/src/main").mkdirs()
        File(root, "app/build.gradle.kts").writeText("a")
        val before = GradleFiles.hash(root)
        File(root, "app/src/main/Main.kt").writeText("fun main() {}")
        assertEquals(before, GradleFiles.hash(root))
        File(root, "app/build.gradle.kts").writeText("b")
        assertNotEquals(before, GradleFiles.hash(root))
        assertEquals("u=gradle-8.9-bin.zip", GradleFiles.withGradleVersion("u=gradle-8.4-bin.zip", "8.9"))
    }

    @Test
    fun buildTreeTracksTasks() {
        var nodes = emptyList<TaskNode>()
        listOf("##TASK start|:app:compile", "bukan penanda", "##TASK end|:app:compile|OK|1500", "##TASK start|:app:dex")
            .forEach { nodes = BuildTreeParser.apply(nodes, it) }
        assertEquals(2, nodes.size)
        assertEquals(1500L, nodes[0].millis)
        assertEquals(":app", nodes[0].module)
        assertEquals("TERPUTUS", BuildTreeParser.finish(nodes)[1].status)
    }

    @Test
    fun variantActionIsValidated() {
        assertTrue(Builder.validAction("variant:app|free/debug|:app:assembleFreeDebug"))
        assertTrue(Builder.validAction("variant:|debug|:assembleDebug"))
        assertFalse(Builder.validAction("variant:../x|debug|:assembleDebug"))
        assertFalse(Builder.validAction("variant:app|debug|:a;rm -rf /"))
    }

    private fun write(root: File, files: Map<String, String>) =
        files.forEach { (path, text) -> File(root, path).apply { parentFile?.mkdirs() }.writeText(text) }

    @Test
    fun everyTemplateGeneratesCompleteProject() {
        for (t in TemplateGenerator.templates) {
            for (java in listOf(false, true)) for (groovy in listOf(false, true)) {
                val files = TemplateGenerator.generate(TemplateSpec(t.id, "Contoh", "com.contoh.app", useJava = java, groovy = groovy))
                val label = "${t.id} java=$java groovy=$groovy"
                files.forEach { (path, text) ->
                    assertFalse("$label $path", '§' in text || "__" in text.replace("__name__", "").replace("__main__", ""))
                    assertTrue("$label $path kosong", text.isNotBlank())
                }
                if (t.gradle) {
                    val ext = if (groovy) "gradle" else "gradle.kts"
                    assertTrue(label, "settings.$ext" in files && "build.$ext" in files)
                    assertTrue(label, "gradle/wrapper/gradle-wrapper.properties" in files)
                }
                if (t.android) assertTrue(label, files.keys.any { it.endsWith("AndroidManifest.xml") })
                if (t.android && t.java && java) assertTrue(label, files.keys.none { it.endsWith(".kt") })
            }
        }
        assertTrue(TemplateGenerator.templates.count { it.android } >= 15)
    }

    @Test
    fun androidTreeGroupsSources() {
        val root = tmp.newFolder("tree")
        write(root, TemplateGenerator.generate(TemplateSpec("views", "Tree", "com.contoh.tree")))
        val nodes = AndroidTree.build(root, null)
        val labels = nodes.map { it.label }
        assertTrue(labels.containsAll(listOf("app", "manifests", "kotlin+java", "res", "Gradle Scripts")) || labels.containsAll(listOf("app", "manifests", "java", "res", "Gradle Scripts")))
        assertTrue("com.contoh.tree" in labels)
        assertTrue("MainActivity.kt" in labels)
        assertEquals(nodes.size, nodes.map { it.key }.distinct().size)
    }
}
