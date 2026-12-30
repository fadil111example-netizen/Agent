// Sumber: termux-app 0.119.0-beta.3 (modul terminal-emulator, Apache 2.0).
plugins { id("com.android.library") }

android {
    namespace = "com.termux.terminal"
    compileSdk = 34
    ndkVersion = "26.1.10909125"
    defaultConfig {
        minSdk = 26
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { ndkBuild { cFlags += listOf("-std=c11", "-Os") } }
    }
    externalNativeBuild { ndkBuild { path = file("src/main/jni/Android.mk") } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies { implementation("androidx.annotation:annotation:1.8.2") }
