import java.net.URI
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val releaseKeystore: String? = System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() && File(it).exists() }

// KeyForge: baca kredensial signing dari keystore.properties
val keyForgeProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.nexus.agent"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.nexus.agent"
        minSdk = 26
        targetSdk = 34
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 2
        versionName = System.getenv("VERSION_NAME") ?: "2.0.0"
        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        // if (releaseKeystore != null) {
            // create("release") {
                // storeFile = File(releaseKeystore)
                // storePassword = System.getenv("KEYSTORE_PASSWORD")
                // keyAlias = System.getenv("KEY_ALIAS")
                // keyPassword = System.getenv("KEY_PASSWORD")
            // }
        // }
        create("release") {
            // [KeyForge]
            keyForgeProps.getProperty("storeFile")?.let { storeFile = rootProject.file(it) }
            storePassword = keyForgeProps.getProperty("storePassword")
            keyAlias = keyForgeProps.getProperty("keyAlias")
            keyPassword = keyForgeProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            // Tanda tangan tetap (bila keystore ada) agar APK baru bisa menimpa yang lama tanpa menghapus data Linux.
            signingConfigs.getByName("release").takeIf { it.storeFile?.exists() == true }?.let { signingConfig = it }
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            // signingConfig = if (releaseKeystore != null) {
                // signingConfigs.getByName("release")
            // } else {
                // // Tanpa keystore sendiri, APK release ditandatangani dengan debug key agar tetap bisa di-install.
                // signingConfigs.getByName("debug")
            // }
        }
    }

    // Lint tidak ikut menggagalkan build release.
    lint { checkReleaseBuilds = false }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.animation.ExperimentalAnimationApi",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.coroutines.FlowPreview",
        )
    }

    buildFeatures {
        compose = true
    }

    packaging {
        // proot dikemas sebagai libproot.so agar boleh dieksekusi dari nativeLibraryDir (bypass W^X Android 10+).
        jniLibs { useLegacyPackaging = true }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation(project(":terminal-view"))

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Editor kode (LGPL-2.1). Versi 0.23.5 dibangun dengan Kotlin 1.9.23, cocok dengan Kotlin 2.0.20 proyek.
    implementation("io.github.Rosemoe.sora-editor:editor:0.23.5")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.apache.commons:commons-compress:1.26.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}


// ---- proot untuk Linux lokal (Ubuntu): diunduh saat build, dikemas sebagai libproot.so + libproot_loader.so
val fetchProot by tasks.registering {
    val outDir = layout.projectDirectory.dir("src/main/jniLibs/arm64-v8a").asFile
    val tmp = layout.buildDirectory.file("proot/proot-android-aarch64.tar.gz").get().asFile
    outputs.dir(outDir)
    onlyIf { !File(outDir, "libproot.so").exists() || !File(outDir, "libproot_loader.so").exists() }
    doLast {
        tmp.parentFile.mkdirs()
        val urls = listOf(
            "https://github.com/green-green-avk/build-proot-android/raw/master/packages/proot-android-aarch64.tar.gz",
            "https://raw.githubusercontent.com/green-green-avk/build-proot-android/master/packages/proot-android-aarch64.tar.gz",
        )
        var ok = false
        for (u in urls) {
            try {
                URI(u).toURL().openStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                ok = true
                break
            } catch (e: Exception) {
                logger.warn("proot: gagal mengunduh $u: ${e.message}")
            }
        }
        if (!ok) throw GradleException("Gagal mengunduh proot (cek koneksi runner).")
        outDir.mkdirs()
        copy {
            from(tarTree(resources.gzip(tmp)))
            include("root/bin/proot", "root/libexec/proot/loader")
            eachFile { path = if (name == "proot") "libproot.so" else "libproot_loader.so" }
            includeEmptyDirs = false
            into(outDir)
        }
        // Pastikan kedua file benar-benar ada, agar APK tanpa proot tidak lolos diam-diam.
        if (!File(outDir, "libproot.so").exists() || !File(outDir, "libproot_loader.so").exists()) {
            tmp.delete()
            throw GradleException("Arsip proot tidak berisi proot + loader yang diharapkan.")
        }
    }
}
tasks.named("preBuild") { dependsOn(fetchProot) }
