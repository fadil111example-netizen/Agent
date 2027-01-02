package com.nexus.agent.studio.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

@Serializable
data class VariantModel(
    val name: String = "",
    val buildType: String = "",
    val flavor: String = "",
    val applicationId: String = "",
    val assembleTask: String = "",
    val outputDir: String = "",
)

@Serializable
data class DependencyModel(
    val configuration: String = "",
    val group: String = "",
    val name: String = "",
    val version: String = "",
    val resolved: String = "",
    val project: String = "",
) {
    val isProject get() = project.isNotEmpty()
    val label get() = if (isProject) "project($project)" else "$group:$name"
    val effectiveVersion get() = resolved.ifEmpty { version }
}

@Serializable
data class ModuleModel(
    val path: String = ":",
    val name: String = "",
    val dir: String = "",
    val type: String = "other",
    val gradleVersion: String = "",
    val namespace: String = "",
    val compileSdk: Int = 0,
    val minSdk: Int = 0,
    val targetSdk: Int = 0,
    val buildTypes: List<String> = emptyList(),
    val flavors: List<String> = emptyList(),
    val variants: List<VariantModel> = emptyList(),
    val dependencies: List<DependencyModel> = emptyList(),
    val unresolved: List<String> = emptyList(),
    val tasks: List<String> = emptyList(),
) {
    val isAndroid get() = type == "app" || type == "library"
}

@Serializable
data class ProjectModel(val gradleVersion: String = "", val modules: List<ModuleModel> = emptyList()) {
    /** Modul yang bisa dijalankan/dibangun (punya varian), aplikasi lebih dulu. */
    val buildable: List<ModuleModel> get() = modules.filter { it.variants.isNotEmpty() }.sortedBy { if (it.type == "app") 0 else 1 }

    fun module(path: String?): ModuleModel? = buildable.firstOrNull { it.path == path } ?: buildable.firstOrNull()

    fun variant(module: ModuleModel, name: String?): VariantModel? =
        module.variants.firstOrNull { it.name == name }
            ?: module.variants.firstOrNull { it.buildType == "debug" }
            ?: module.variants.firstOrNull()
}

object ModelParser {
    val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    fun parseModule(text: String): ModuleModel? = runCatching { json.decodeFromString(ModuleModel.serializer(), text) }.getOrNull()

    /** Gabungkan JSON per modul. null bila tidak satu pun bisa dibaca. */
    fun parse(texts: List<String>): ProjectModel? {
        val modules = texts.mapNotNull(::parseModule).sortedBy { it.path }
        if (modules.isEmpty()) return null
        return ProjectModel(modules.first().gradleVersion, modules)
    }
}

/** Sidik jari berkas-berkas Gradle; dipakai untuk cache sync dan banner "Sync Now". */
object GradleFiles {
    fun isGradleFile(name: String): Boolean =
        name.endsWith(".gradle") || name.endsWith(".gradle.kts") || name == "gradle.properties" ||
            name.endsWith(".versions.toml") || name == "gradle-wrapper.properties"

    fun isGradleProject(root: File): Boolean =
        listOf("settings.gradle.kts", "settings.gradle", "build.gradle.kts", "build.gradle").any { File(root, it).isFile }

    fun list(root: File): List<File> = root.walkTopDown().maxDepth(4)
        .onEnter { it == root || (it.name != "build" && it.name != "src" && !it.name.startsWith(".")) }
        .filter { it.isFile && isGradleFile(it.name) }
        .sortedBy { it.path }
        .toList()

    fun hash(root: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        list(root).forEach { f ->
            md.update(f.relativeTo(root).path.toByteArray())
            md.update(0)
            md.update(f.readBytes())
            md.update(0)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Ganti versi di gradle-wrapper.properties (tombol perbaikan). */
    fun withGradleVersion(properties: String, version: String): String =
        properties.replace(Regex("gradle-[0-9][0-9A-Za-z.\\-]*?-(bin|all)\\.zip")) { "gradle-$version-${it.groupValues[1]}.zip" }
}
