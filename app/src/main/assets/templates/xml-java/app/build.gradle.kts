plugins {
    id("com.android.application")
}

android {
    namespace = "__PKG__"
    compileSdk = __COMPILESDK__

    defaultConfig {
        applicationId = "__PKG__"
        minSdk = __MINSDK__
        targetSdk = __TARGETSDK__
        versionCode = 1
        versionName = "1.0"
    }
    buildTypes {
        release {
            // Ganti dengan keystore sendiri sebelum dipublikasikan.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}
