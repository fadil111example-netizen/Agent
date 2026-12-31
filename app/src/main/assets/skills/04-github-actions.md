---
name: Android di GitHub Actions
description: Kombinasi versi yang cocok dan workflow build APK
---
Versi: Gradle 8.4, AGP 8.3.2, Kotlin 2.0.20 (plugin org.jetbrains.kotlin.plugin.compose bila Compose), JDK 17, compileSdk/targetSdk 34, minSdk 26. gradle-wrapper.properties: distributionUrl=https\://services.gradle.org/distributions/gradle-8.4-all.zip
gradle-wrapper.jar adalah biner dan tidak bisa kamu tulis; jadi workflow memasang Gradle sendiri:
```yaml
name: Build APK
on: { workflow_dispatch: {}, push: { branches: [main] } }
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v7
      - uses: actions/setup-java@v6
        with: { distribution: temurin, java-version: '17' }
      - uses: gradle/actions/setup-gradle@v6
        with: { gradle-version: '8.4' }
      - run: gradle :app:assembleDebug --stacktrace
      - uses: actions/upload-artifact@v7
        with: { name: apk, path: app/build/outputs/apk/debug/*.apk, if-no-files-found: error }
```
Release hanya bila diminta: keystore lewat Secrets (KEYSTORE_BASE64), jangan ditulis di repo.
gradle.properties wajib: android.useAndroidX=true
Bila pengguna mengirim log gagal: cari baris `e:` dan "What went wrong", perbaiki akar masalahnya, lalu periksa pola yang sama di seluruh proyek.
