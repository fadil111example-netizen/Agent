# CHANGELOG — Tab Studio

Status memakai tiga label:

- **[T]** selesai dan diuji otomatis (unit test atau build nyata di mesin pengembang).
- **[B]** selesai, lolos kompilasi, **belum diuji di HP/emulator**.
- **[X]** belum dikerjakan.

Tidak ada emulator atau perangkat. Sebagian layar dijalankan di JVM dengan Robolectric (uji sementara, tidak disertakan di ZIP). Yang **lulus** di sana:

- Home menampilkan proyek; wizard terbuka dan masuk ke langkah 2.
- Workspace: buka berkas, sunting, ubah berkas dari luar, dialog konflik (disk tidak tertimpa), lihat diff, pakai versi disk, urungkan/ulangi.
- Ketujuh panel bawah bisa dibuka; pindah tab mempertahankan riwayat undo.
- Lembar Pengaturan Studio terbuka.

**Belum beres:** dialog command palette / buka cepat membuat uji Compose tidak pernah "idle". Auto-fokus kolom pencarian sudah saya hapus sebagai dugaan perbaikan, tetapi **belum diuji ulang**. Periksa di HP apakah membuka palette membuat aplikasi tersendat atau panas.

Gestur, IME, keyboard fisik, tampilan visual, proot, dan performa **belum diuji**. Label [B] di bawah berarti belum diuji di HP.

## Hasil verifikasi

- `:app:compileDebugKotlin`, `:app:testDebugUnitTest`, `:app:assembleDebug` berhasil (JDK 17, SDK 34, x86_64).
- `assembleRelease` tidak dijalankan karena keystore tidak tersedia (memang tidak dibaca).
- `.github/workflows/build.yml` tidak diubah.
- Template dibuat dengan placeholder yang sama seperti aplikasi lalu di-build lewat `nx-build.sh` (Gradle 8.9, x86_64): Compose, MVVM Compose, Room, Retrofit, multi-module, library (termasuk unit test), XML Kotlin, XML Java, Kotlin konsol, Java, Python, Node, C++ **berhasil**. NDK C++ **tidak diuji**. Di HP (arm64, proot) belum diuji.
- Di skrip yang sama: `readlnOrNull()` tanpa terminal langsung mendapat EOF; berkas yang dihapus ikut tersinkron.

## Tahap 1 — Bug & fondasi

| # | Bug (bukti di kode lama) | Perbaikan | Status |
|---|---|---|---|
| 1 | `EditorDocument.save()` menulis tanpa membandingkan isi disk, sehingga menimpa suntingan agen | Hash isi dibandingkan; dialog pakai disk / pakai saya / lihat diff | [T] logika, [B] dialog |
| 2 | `loadPage()` mengosongkan undo (ganti semua, pindah halaman) | Pagination dihapus; tiap tab punya buffer dengan riwayat undo; ganti semua = satu langkah urungkan | [B] |
| 3 | Buffer disimpan di `remember` | ViewModel + draf di disk + tab, kursor, scroll dipulihkan | [T] draf, [B] pemulihan layar |
| 4 | `Studio.create/delete`, `save` di main thread | Dipindah ke `Dispatchers.IO` | [B] |
| 5 | `input()` / `readLine()` menggantung | Skrip konsol dibuka di terminal interaktif; tanpa terminal stdin = EOF | [T] deteksi, [B] terminal |
| 6 | Ganti nama menutup tab | Tab, sesi, pin, penanda ikut pindah | [T] remap, [B] UI |
| 7 | Satu slot tugas | Antrean dengan status dan batal (`TaskQueue`) | [B] |
| 8 | WebView pratinjau `allowFileAccess=true` | Origin semu, tanpa akses file/content, tidak bisa keluar folder proyek | [B] |
| 8 | Build UI dan tool agen bisa berjalan bersamaan pada salinan kerja yang sama | Kunci build | [B] |
| 8 | Ekspor ZIP mengikuti symlink ke luar proyek | Disaring | [B] |
| 8 | Hook / fsmonitor git dari proyek impor bisa mengeksekusi kode | Dimatikan saat git dijalankan Studio | [B] |

Catatan: filter `.git/config` jenis `filter.*.clean` tidak dinonaktifkan; jangan jalankan operasi Git pada ZIP yang tidak dipercaya.

## Tahap 2 — Editor

- [B] `sora-editor` 0.23.5 lewat `AndroidView`.
- **Keputusan:** grammar TextMate **tidak** dipakai. Sebagai gantinya ada lexer inkremental sendiri: lebih ringan di RAM, tanpa berkas grammar dan desugaring tambahan. Konsekuensinya pewarnaan lebih sederhana daripada TextMate.
- [T] Highlight Kotlin, Java, XML, Gradle, C/C++, Python, JS, TS, JSON, HTML, CSS, smali, Markdown, YAML, shell, properties/TOML (10.000 baris ditokenisasi < 3 dtk di unit test; **kelancaran gulir di HP belum diukur**).
- [B] Auto-complete (kata kunci, kata di berkas, simbol proyek, snippet), auto-close, pencocokan kurung, auto-indent, Tab/Shift-Tab, komentar, duplikat/pindah/hapus baris, pilih kata/blok, word wrap, cubit-zoom.
- [B] Cari & ganti (regex, huruf besar/kecil, kata utuh, jumlah, sebelumnya/berikutnya); ganti se-proyek dengan pratinjau.
- [B] Bilah simbol per bahasa, panah, Home/End, pilih semua, salin, tempel; pintasan keyboard fisik.
- [B] Outline, lompat ke simbol, ke definisi (berbasis indeks nama), penanda baris, error/warning di gutter dan baris.
- [B] Tema gelap, AMOLED, terang, kontras tinggi; 3 font; ukuran; tersimpan.
- [X] **Code folding** (melipat blok). sora-editor hanya menampilkan garis panduan blok.

## Tahap 3 — Tampilan & UX

- [B] Home: cari, urutkan, filter, pin, terakhir dibuka, ukuran, menu proyek, branch Git, pemakaian penyimpanan, loading/kosong.
- [B] Wizard 2 langkah, ikon, pencarian, minSdk/targetSdk, validasi per kolom.
- [B] Drawer berkas, ikon per jenis, breadcrumb, tab (sematkan, tutup lainnya/semua), bilah status, panel bawah bisa ditarik, command palette, buka cepat, tata letak lebar, pengaturan, panduan.
- [B] Aksesibilitas: label pada ikon; sebagian besar target ≥ 48 dp (tombol tutup tab 40 dp, chip mengikuti bawaan Material).

## Tahap 4 — File manager & Git

- [B] Multi-pilih, salin/potong/tempel, duplikat, impor, bagikan, info, tempat sampah (`.nexus-trash`), berkas tersembunyi, pratinjau gambar & Markdown, riwayat lokal.
- [B] Git: init, status, diff, stage, commit, log, branch, checkout, merge, stash, pull, push, clone (branch, dangkal, progres), konflik (milik saya/mereka/keduanya).
- [T] Parser status, penyelesaian konflik, sensor token. Perintah git sendiri [B].
- [B] Token di Android Keystore (AES-GCM); diberikan lewat `GIT_ASKPASS` hanya untuk github.com; berkas sementara dihapus.
- [B] GitHub Actions: jalankan (`workflow_dispatch`), status, log job, unduh artifact APK. **Belum diuji terhadap API sungguhan.**

## Tahap 5 — Build & diagnosa

- [B] Debug/release/clean/tugas Gradle bebas, riwayat, durasi, progres, notifikasi, batal.
- [B] Sinkron inkremental dan `--build-cache`.
- **Keputusan:** Gradle daemon tetap mati. Tiap build adalah proses proot terpisah, jadi daemon tidak bisa dipakai ulang.
- [T] Parser error Kotlin, javac, AAPT2, CMake, Gradle, Python, Node + saran.
- [B] Pasang & Buka aplikasi; penjelasan batasan logcat.
- [B] Dependensi: cari Maven Central / Google Maven (grup:artefak), tambah ke Gradle atau version catalog, cek pembaruan.
- [B] Toolchain: ukuran terpakai, hapus, perbaiki, bersihkan cache, cek ruang sebelum memasang (unduhan lanjutan sudah ada di skrip lama).

## Tahap 6 — AI di Studio

- [B] Panel chat memakai `AgentEngine` dan provider yang ada; konteks berkas aktif, seleksi, `@berkas`, hasil build; aksi jelaskan/perbaiki/refactor/test/dokumentasi.
- [T] Checkpoint, terima/tolak per blok, rollback (logika); [B] tampilannya.
- [B] Mode otomatis build → perbaiki → build, dengan batas percobaan dan Stop.
- [T] Di sesi Studio, perintah berisiko (`rm`, `git push/reset`, pasang paket, dll.) tetap meminta persetujuan walau "auto izinkan" aktif (deteksi pola; bukan sandbox).
- Catatan: tool tulis berkas agen tetap mengikuti pengaturan izin Anda; perubahan ditinjau **sesudah** diterapkan (bisa ditolak per blok).
- Catatan: checkpoint hanya mencakup berkas teks ≤ 600 KB (maks 4000 berkas / 30 MB).
- [X] Saran inline.

## Tahap 7 — Kecerdasan bahasa

- [X] **LSP (clangd, Python, TypeScript, Java/Kotlin), hover, rename simbol, format, diagnostik langsung.** Tidak ada bagian setengah jadi di UI. Yang tersedia hanya "ke definisi" berbasis indeks nama.

## Berkas

Baru:

- `studio/core/`: `TextDocument`, `Diff`, `Search`, `Lang`, `Lexer`, `CodeOps`, `GitParse`, `Deps`
- `studio/`: `Problems`, `StudioStore`, `TaskQueue`, `FileOps`, `TokenVault`, `Git`, `Remote`, `Checkpoint`, `Runner`
- `ui/studio/editor/`: `NexusLanguage`, `NexusEditorView`, `EditorController`
- `ui/studio/`: `StudioViewModel`, `EditorPane`, `FileTree`, `Panels`, `GitPanel`, `AiPanel`, `StudioDialogs`, `NewProjectSheet`
- `test/.../StudioCoreTest.kt`
- `assets/templates/`: `mvvm-compose`, `room`, `retrofit`, `multi-module`, `library`

Diubah:

- `WorkspaceScreen` (ditulis ulang), `StudioScreen`, `ToolchainScreen`, `Builder`, `Studio`
- `nx-build.sh`, `AndroidManifest.xml` (`<queries>` launcher), `app/build.gradle.kts`, template lama
- Di luar Studio (dibutuhkan Studio): `App.kt` (parameter), `AgentEngine`/`Permissions` (penjaga perintah), `TerminalActivity`/`TerminalSessions` (folder & perintah awal)

Dihapus: `ui/studio/EditorState.kt`, `ui/studio/CodeEditor.kt` (dua test editor lama diganti test baru).

`Highlighter.kt` dipertahankan karena masih dipakai tab APK.

## Library baru

| Library | Versi | Lisensi |
|---|---|---|
| `io.github.Rosemoe.sora-editor:editor` | 0.23.5 | LGPL-2.1 |

LGPL mewajibkan pencantuman lisensi dan memungkinkan pengguna mengganti pustaka tersebut. Perhatikan ini bila APK didistribusikan.

Template (hanya di proyek yang dibuat pengguna): Room 2.6.1, KSP 2.0.20-1.0.25, Retrofit 2.11.0 (semuanya Apache-2.0), JUnit 4.13.2 (EPL-1.0).
