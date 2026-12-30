#!/bin/bash
# Ringkasan alat yang benar-benar bisa dijalankan. Dipakai pemasang, Terminal, dan agen.
[ -f /etc/profile.d/nexus.sh ] && . /etc/profile.d/nexus.sh
check() { # nama, perintah uji
  if eval "$2" >/dev/null 2>&1; then echo "✔ $1"; else echo "✖ $1 (belum tersedia)"; fi
}
check "ghidra"     '[ -x /opt/tools/ghidra/support/analyzeHeadless ]'
check "rea"        'command -v rea || [ -s /root/.nvm/nvm.sh ] && . /root/.nvm/nvm.sh && command -v rea'
check "node 24+"   '[ -s /root/.nvm/nvm.sh ] && . /root/.nvm/nvm.sh; [ "$(node -p "process.versions.node.split(\".\")[0]")" -ge 24 ]'
for t in java jadx apktool apksigner zipalign adb gdb lldb objdump wasm2wat tshark sigrok-cli binwalk unblob rtl_433 frida mitmdump vineflower kuna ilspycmd chromium wakaru craft-anything-cli; do
  check "$t" "command -v $t"
done
check "rizin"      'rizin -v'
check "pwntools"   'python3 -c "import pwn"'
