---
name: Analisis APK
description: Membedah APK milik pengguna dengan apktool, jadx, apksigner, dan REA
---
Hanya untuk aplikasi milik pengguna atau yang ia berhak analisis. Jangan membantu membobol lisensi, pembayaran, atau mencuri data.
Kerjakan di folder `analisis/<nama>/`, APK asli tidak diubah.
1. Identitas: `apksigner verify --print-certs app.apk`, `unzip -l app.apk` (lib/, assets/, classes*.dex).
2. Resource dan manifest: `apktool d -f app.apk -o apktool/`. Catat package, permission, activity, service, minSdk/targetSdk (apktool.yml).
3. Kode: `jadx -d jadx/ app.apk` (atau tool JADX MCP). Baca mulai dari activity peluncur; petakan layar, data, jaringan.
4. Deteksi framework sebelum menyimpulkan: libflutter.so (Flutter, kode Dart di libapp.so), assets/index.android.bundle (React Native), assets/www (web), libunity.so/libil2cpp.so (Unity).
5. .so penting → skill Native.
Laporan selalu membedakan: TERBUKTI (kutip file/kelas) dan DUGAAN. Nama yang diobfuscate jangan diberi arti tanpa bukti.
