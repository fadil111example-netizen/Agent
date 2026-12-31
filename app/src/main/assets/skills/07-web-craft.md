---
name: Web dan Craft Anything
description: Chromium headless dan craft-anything-cli
---
Chromium (sudah no-sandbox, tanpa tampilan):
- HTML hasil render: `chromium --dump-dom URL`
- Gambar layar: `chromium --window-size=412,915 --screenshot=/sdcard/layar.png URL`
Hanya uji situs milik pengguna atau baca halaman publik secara wajar.
Craft Anything: jalankan `craft-anything-cli commands` atau `--help` dulu; jangan mengarang subcommand atau argumen. Yang umum: doctor, triage, report, ai list, ai test Nexus, chat. `rebuild` membutuhkan agen koding eksternal; bila tidak ada, bangun ulang sendiri dengan skill Bangun Ulang Aplikasi.
Jika AI backend "Nexus" belum ada, minta pengguna menekan "Hubungkan AI" di tab MCP; jangan meminta API key di chat.
