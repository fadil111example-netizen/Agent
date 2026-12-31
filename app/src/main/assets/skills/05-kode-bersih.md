---
name: Kode Bersih Anti Error
description: Aturan menulis dan memeriksa kode sebelum diserahkan
---
Sebelum mengubah: baca seluruh file terkait dan pemanggilnya. Ubah seperlunya.
Periksa sebelum menyerahkan:
- Setiap simbol punya import dan definisi; nama package sama dengan folder.
- Di string Kotlin, `$` milik shell harus ditulis `\$`.
- Di build.gradle.kts, `java.x.Y` harus di-import di atas (kata `java` bentrok dengan ekstensi Gradle).
- Semua R.string/R.drawable/tema yang dirujuk ada; semua Activity/Service terdaftar di manifest (android:exported diisi bila ada intent-filter).
- Null dan error ditangani; I/O dan jaringan tidak di main thread; state Compose memakai remember.
- Tidak ada dependensi karangan, TODO, kode mati, atau rahasia yang tertulis di kode.
Kamu tidak bisa mengompilasi Android di sini: katakan "belum di-build" sampai log GitHub Actions membuktikannya.
