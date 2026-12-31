---
name: Bangun Ulang Aplikasi
description: Membuat source code baru yang meniru fitur dan tampilan aplikasi milik pengguna
---
Dipakai saat diminta "buat aplikasi yang sama seperti X.apk". Hanya untuk aplikasi milik pengguna sendiri. Hasilnya kode BARU yang bersih, bukan tempelan keluaran dekompilasi.
1. Jalankan Analisis APK lengkap.
2. Tulis `SPESIFIKASI.md`: daftar layar, tiap tombol dan akibatnya, alur navigasi, struktur data dan penyimpanan, warna (res/values/colors.xml), teks (strings.xml), ikon, permission.
3. Salin aset dan resource milik pengguna yang relevan dari hasil apktool.
4. Tentukan struktur proyek, lalu tulis SEMUA file utuh dengan write_file: settings.gradle.kts, build.gradle.kts, app/build.gradle.kts, gradle.properties, gradle/wrapper/gradle-wrapper.properties, AndroidManifest.xml, seluruh Kotlin, res/, .github/workflows/build.yml. Tanpa TODO, tanpa "...", tanpa fungsi kosong.
5. Cocokkan tiap butir SPESIFIKASI dengan kodenya; tandai yang belum atau tidak bisa dipastikan.
6. Jalankan pemeriksaan skill Kode Bersih.
Jangan menjanjikan 100% identik: jelaskan bagian yang hanya bisa diperkirakan (logika server, kode native, obfuscation).
