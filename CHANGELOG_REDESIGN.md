# CHANGELOG — Redesign Tab Studio

## Status: BELUM DI-COMPILE

Tidak ada Gradle, SDK, JDK, atau build yang dijalankan. Tidak ada kode yang pernah dieksekusi di HP.
Pemeriksaan yang dilakukan hanya statis: import, kurung, deklarasi ganda, sintaks shell `nx-build.sh` (`bash -n`),
dan pembacaan ulang signature. **Build pertama di GitHub Actions bisa gagal kompilasi**; kirim log error-nya bila terjadi.

Unit test ditulis (`app/src/test/.../StudioSyncTest.kt`) tetapi **tidak dijalankan**.

## Perubahan per layar

### Sistem desain (`ui/studio/design/`)
- Lapisan warna latar / panel / terangkat / menu, garis tipis, radius 6–12 dp, aksen mengikuti tema aplikasi. Gelap, AMOLED, terang.
- Komponen: StudioTopBar, ToolWindow, StatusBar, ProjectCard, TemplateCard, ProgressStrip, SegmentedChip, EmptyState, SheetHeader, ikon berkas berwarna.
- `StudioTheme` juga membungkus panel lama (Git, AI, Cari, Terminal) sehingga ikut berubah warna dan bentuk.

### Home
- Kartu gradasi besar diganti satu baris status toolchain yang bisa diketuk.
- Grid 2×2: Proyek Baru, Buka, Clone Git, Impor ZIP.
- Daftar proyek: ikon huruf, path, jenis, cabang Git, waktu, menu ⋮. Cari & urutkan di balik ikon.
- Onboarding sekali: toolchain, ruang kosong, RAM.

### Proyek Baru (layar penuh)
- Grid 2 kolom berisi pratinjau HP yang digambar Compose; kategori Semua/Android/Native/Konsol/Web.
- 15 template Android (termasuk NDK C++) + C++, Kotlin, Java, Python, Node, Web.
- Langkah 2: nama, paket, lokasi, bahasa, minSdk, targetSdk, Kotlin DSL/Groovy, validasi langsung.
- Java tersedia untuk: No Activity, Empty Views, Library, NDK C++ (dan konsol Java). Template Compose hanya Kotlin.
- Lokasi: penyimpanan bersama (bila diizinkan) atau internal aplikasi.

### Workspace
- Top bar: drawer, nama + modul, Build Variant, Run/Stop, Sync, menu. Saat keyboard muncul: top bar ringkas, baris tool window disembunyikan.
- Drawer dengan rail: Project, Search, Git, Dependencies, Build Variants.
- Project: mode **Android** (manifests, java/kotlin, res, cpp, assets, Gradle Scripts) dan **Files**. Tekan lama berkas di mode Android → tampilkan di Files.
- Tab editor 36 dp dengan titik penanda belum disimpan.
- Bar simbol: `{ } ( ) ; = . " < >` di depan.
- Layar kosong: pintasan + berkas terakhir. Saat pertama kali dibuka, berkas utama (mis. MainActivity) otomatis terbuka.
- Satu baris bawah: posisi kursor + Build, Logs, Problems, Terminal, Git, AI (ikon + badge). Panel bisa ditarik dan dibuka penuh.

### Project Sync (baru)
- `nx-sync.gradle` (init script sendiri) menulis model tiap modul ke JSON: build type, flavor, varian, dependensi (deklarasi & hasil resolusi), SDK, daftar task.
- Berjalan lewat `nx-build.sh` di proot: Gradle diunduh bila belum ada; `gradlew` dibuat bila proyek belum punya.
- Otomatis saat proyek dibuka/dibuat/diimpor (bisa dimatikan di Pengaturan Studio). Setelah berkas Gradle berubah muncul banner **Sync Now**.
- Progres selalu indeterminate (jumlah total tidak diketahui). Yang ditampilkan: tahap 1–5, waktu berjalan, nama berkas yang benar-benar masuk cache Gradle (dipantau tiap 2 detik), log, Batal.
- Cache per sidik jari berkas Gradle; mode offline dicoba bila cache cocok atau tidak ada jaringan, lalu diulang online bila gagal.
- Kegagalan dijelaskan dalam Bahasa Indonesia dengan tombol perbaikan.
- Satu proses Gradle pada satu waktu; batas heap mengikuti RAM (logika lama `nx-build.sh`: 35%, 768–2048 MB).

### Build & Run
- Build Variants per modul, tersimpan, dipakai tombol Run.
- Run: simpan → build varian → penginstal sistem → aplikasi dibuka otomatis saat Anda kembali ke Studio.
- Panel Build: pohon task dengan status & durasi nyata (`nx-events.gradle`), error bisa diketuk, ukuran APK, Pasang/Buka/Bagikan, riwayat.
- Panel Logs: log mentah tugas dan sync. Notifikasi selesai build memakai yang sudah ada.

## File

**Baru:** `ui/studio/design/{Tokens,Components,FileIcons,DevicePreview}.kt`, `ui/studio/{NewProjectScreen,DrawerPanels,BuildPanels,WorkspaceParts}.kt`,
`studio/sync/{SyncModel,SyncProgress,SyncDiagnosis,SyncManager,AndroidTree}.kt`, `studio/template/TemplateGenerator.kt`,
`studio/{BuildTree,RunController}.kt`, `assets/linux/{nx-sync,nx-events}.gradle`, `StudioSyncTest.kt`.

**Ditulis ulang:** `StudioScreen.kt`, `WorkspaceScreen.kt`.

**Diubah:** `Studio.kt`, `Builder.kt`, `StudioStore.kt`, `StudioViewModel.kt`, `EditorPane.kt` (bar simbol), `Panels.kt` (OutputPanel dihapus),
`StudioDialogs.kt`, `GitPanel.kt` (satu baris), `nx-build.sh`.

**Dihapus:** seluruh `assets/templates/` (diganti generator). `NewProjectSheet.kt` dikosongkan.
Bila Anda mengunggah ZIP menimpa repo lama, folder `app/src/main/assets/templates/` akan tertinggal; hapus manual (tidak merusak build, hanya menambah ukuran APK).

Tidak disentuh: tab lain, APK Lab, Terminal, toolchain, signing, keystore, `applicationId`, berkas Gradle proyek, `build.yml`.

## Belum selesai / keterbatasan
- **Pratinjau XML layout: tidak dikerjakan.**
- **Template belum pernah di-build.** Isi dan versinya perlu diuji satu per satu di HP.
- Init script Gradle belum pernah dijalankan; ini bagian paling berisiko bersama kompilasi Kotlin.
- Stop membatalkan build/pemasangan. Aplikasi yang sudah terbuka tidak bisa dimatikan dari Studio (batasan Android).
- Menu operasi berkas lengkap (ganti nama, salin, hapus) ada di mode Files, bukan mode Android.
- Run memasang satu APK (universal/arm64 bila ada ABI split).
- `EditorState.kt` dan `CodeEditor.kt` lama masih ada di repo (sudah ada sebelum perubahan ini; tidak disentuh).

## GitHub Actions
`.github/workflows/build.yml` tetap cocok (`assembleRelease`, tanpa dependensi atau berkas Gradle baru).
Workflow itu tidak menjalankan unit test. Bila ingin: tambahkan langkah `bash gradlew :app:testDebugUnitTest`.

## Cara mengetes di HP
1. Push ke `main`, tunggu Actions, pasang APK (tanda tangan sama agar data Linux tidak hilang).
2. Tab Studio: lihat Home baru dan onboarding; bila perlu **Pasang** toolchain.
3. Proyek Baru → Empty Compose → Buat. Harus: MainActivity terbuka, strip sync muncul, tahap berganti.
4. Setelah sync: drawer → Project (mode Android), Dependencies, Build Variants.
5. Run → konfirmasi pemasangan → kembali ke Studio → aplikasi terbuka. Cek pohon task di panel Build.
6. Ubah `app/build.gradle.kts` lalu simpan → banner Sync Now.
7. Buat kesalahan kode → Run → ketuk error → kursor ke barisnya.
8. Mode pesawat → Sync: harus memakai cache atau menjelaskan bahwa cache belum lengkap.
9. Buka keyboard di editor: baris tool window hilang; buka Terminal/AI dan ketik: panel membesar.
10. Coba template lain (Room, Retrofit, Multi-module, Java Views, Groovy, NDK).
