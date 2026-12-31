---
name: Analisis Native
description: Ghidra, Rizin, Kuna, GDB untuk .so dan ELF
---
1. Awali murah: `file`, `rabin2`/`rz-bin -I -s -z`, `objdump -T`, `strings -n 6`.
2. Dekompilasi: tool REA (open_binary lalu cari fungsi dan pseudocode), bawaan Ghidra. Analisis pertama bisa lama; jangan diulang karena tidak sabar.
3. Cek silang bila perlu: `rizin -q -c "aaa; afl; pdf @ sym.nama" lib.so`, atau open_binary provider_id=kuna.
4. JNI: cari Java_* dan JNI_OnLoad/RegisterNatives, cocokkan dengan method native di hasil jadx.
5. gdb/lldb/frida: jangan menjanjikan tracing aplikasi Android; di proot tanpa root umumnya tidak bisa.
Kutip alamat dan nama fungsi sebagai bukti. Hopper, IDA, JEB butuh lisensi: jangan dipakai.
