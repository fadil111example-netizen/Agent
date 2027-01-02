package com.nexus.agent.studio.sync

import java.io.File

/** Satu baris pada tree mode "Android". [file] null = simpul grup. */
data class AndroidNode(
    val key: String,
    val label: String,
    val depth: Int,
    val file: File? = null,
    val group: Boolean = false,
    val open: Boolean = false,
    val hint: String = "",
)

/**
 * Tampilan proyek seperti IDE Android: per modul (manifests, java, res, cpp, assets) + Gradle Scripts.
 * [toggled] berisi key yang keadaan buka/tutupnya dibalik dari bawaan.
 */
object AndroidTree {
    private class Module(val path: String, val dir: File)

    private fun modules(root: File, model: ProjectModel?): List<Module> {
        val fromModel = model?.modules.orEmpty()
            .map { Module(it.path, if (it.dir.isEmpty()) root else File(root, it.dir)) }
            .filter { File(it.dir, "src").isDirectory }
        if (fromModel.isNotEmpty()) return fromModel
        // Belum sync: tebak modul dari folder yang punya src + skrip build.
        return root.walkTopDown().maxDepth(2)
            .onEnter { it == root || (it.name != "build" && it.name != "src" && !it.name.startsWith(".")) }
            .filter { d ->
                d.isDirectory && File(d, "src").isDirectory &&
                    (File(d, "build.gradle.kts").isFile || File(d, "build.gradle").isFile)
            }
            .map { Module(if (it == root) ":" else ":" + it.relativeTo(root).path.replace(File.separatorChar, ':'), it) }
            .sortedBy { it.path }
            .toList()
    }

    private fun sourceSets(module: File): List<File> = File(module, "src").listFiles().orEmpty()
        .filter { it.isDirectory }
        .sortedWith(compareBy<File> { if (it.name == "main") 0 else 1 }.thenBy { it.name })

    private fun children(dir: File) = dir.listFiles().orEmpty()
        .filter { !it.name.startsWith(".") }
        .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })

    fun build(root: File, model: ProjectModel?, toggled: Set<String> = emptySet()): List<AndroidNode> {
        val out = ArrayList<AndroidNode>()
        fun group(key: String, label: String, depth: Int, defaultOpen: Boolean, hint: String = ""): Boolean {
            val open = defaultOpen != (key in toggled)
            out += AndroidNode(key, label, depth, group = true, open = open, hint = hint)
            return open
        }
        fun file(f: File, depth: Int, hint: String = "", label: String = f.name) {
            if (out.size < 3000) out += AndroidNode(f.path, label, depth, file = f, hint = hint)
        }

        for (module in modules(root, model)) {
            val m = module.path
            val label = if (m == ":") root.name else m.removePrefix(":")
            if (!group("m$m", label, 0, true)) continue
            val sets = sourceSets(module.dir)

            val manifests = sets.map { it to File(it, "AndroidManifest.xml") }.filter { it.second.isFile }
            if (manifests.isNotEmpty() && group("m$m/manifests", "manifests", 1, true)) {
                manifests.forEach { (set, f) -> file(f, 2, if (set.name == "main") "" else set.name) }
            }

            val codeRoots = sets.flatMap { set -> listOf("java", "kotlin").map { set to File(set, it) } }.filter { it.second.isDirectory }
            if (codeRoots.isNotEmpty()) {
                val name = if (codeRoots.any { it.second.name == "kotlin" }) "kotlin+java" else "java"
                if (group("m$m/java", name, 1, true)) {
                    for ((set, codeRoot) in codeRoots) {
                        val packages = codeRoot.walkTopDown()
                            .filter { d -> d.isDirectory && d.listFiles().orEmpty().any { it.isFile } }
                            .sortedBy { it.path }.take(400)
                        for (dir in packages) {
                            val pkg = dir.relativeTo(codeRoot).path.replace(File.separatorChar, '.').ifEmpty { "(default)" }
                            val test = if (set.name == "main") "" else set.name
                            if (group("p${dir.path}", pkg, 2, set.name == "main", test)) {
                                children(dir).filter { it.isFile }.forEach { file(it, 3) }
                            }
                        }
                    }
                }
            }

            val cpp = sets.map { File(it, "cpp") }.filter { it.isDirectory }
            if (cpp.isNotEmpty() && group("m$m/cpp", "cpp", 1, false)) {
                cpp.forEach { d -> d.walkTopDown().filter { it.isFile }.sortedBy { it.path }.forEach { file(it, 2, label = it.relativeTo(d).path) } }
            }

            val resRoots = sets.map { it to File(it, "res") }.filter { it.second.isDirectory }
            if (resRoots.isNotEmpty() && group("m$m/res", "res", 1, false)) {
                // values, values-night, values-in → satu grup "values" dengan keterangan qualifier.
                val folders = resRoots.flatMap { (set, res) -> res.listFiles().orEmpty().filter { it.isDirectory }.map { set to it } }
                    .groupBy { it.second.name.substringBefore('-') }.toSortedMap()
                for ((type, dirs) in folders) {
                    if (!group("m$m/res/$type", type, 2, false)) continue
                    dirs.flatMap { (set, d) -> children(d).filter { it.isFile }.map { Triple(set, d, it) } }
                        .sortedBy { it.third.name.lowercase() }
                        .forEach { (set, d, f) ->
                            val hint = listOf(d.name.substringAfter('-', ""), if (set.name == "main") "" else set.name)
                                .filter { it.isNotEmpty() }.joinToString(" · ")
                            file(f, 3, hint)
                        }
                }
            }

            val assets = sets.map { File(it, "assets") }.filter { it.isDirectory }
            if (assets.isNotEmpty() && group("m$m/assets", "assets", 1, false)) {
                assets.forEach { d -> d.walkTopDown().filter { it.isFile }.sortedBy { it.path }.forEach { file(it, 2, label = it.relativeTo(d).path) } }
            }
        }

        val scripts = GradleFiles.list(root)
        if (scripts.isNotEmpty() && group("scripts", "Gradle Scripts", 0, true)) {
            scripts.forEach { f ->
                val parent = f.parentFile
                val hint = when {
                    f.name.startsWith("build.gradle") -> if (parent == root) "Project" else "Module :" + parent!!.relativeTo(root).path.replace(File.separatorChar, ':')
                    f.name.startsWith("settings.gradle") -> "Settings"
                    f.name.endsWith(".toml") -> "Version Catalog"
                    f.name == "gradle-wrapper.properties" -> "Versi Gradle"
                    else -> "Properti"
                }
                file(f, 1, hint)
            }
        }
        return out.distinctBy { it.key }
    }
}
