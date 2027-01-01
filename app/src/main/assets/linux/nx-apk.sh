#!/usr/bin/env bash
# APK Lab: nx-apk.sh decode APK OUT full|smali|res  |  java APK OUT  |  smali2java FILE OUT  |  rebuild DIR OUT.apk
set -euo pipefail
OPT=${NX_OPT:-/opt}
APKLAB=$OPT/apklab
TOOLS=$OPT/android-tools
KEY=${NX_KEYDIR:-/root/.nexus}/debug.keystore
die() { echo "GAGAL: $*"; exit 1; }

[ -f "$APKLAB/apktool.jar" ] && [ -x "$APKLAB/jadx/bin/jadx" ] || die "APK Lab belum dipasang (Studio → Toolchain → APK Lab)"
if [ -z "${JAVA_HOME:-}" ]; then
  for d in /usr/lib/jvm/java-*-openjdk-*; do [ -x "$d/bin/java" ] && export JAVA_HOME=$d; done
fi
export PATH="${JAVA_HOME:-/usr}/bin:$PATH"
MEM=$(awk '/MemTotal/ {m=int($2/1024*0.35); if (m<768) m=768; if (m>2048) m=2048; print m}' /proc/meminfo 2>/dev/null || echo 1536)
apktool() { java -Xmx${MEM}m -jar "$APKLAB/apktool.jar" "$@"; }
jadx() { JAVA_OPTS="-Xmx${MEM}m" "$APKLAB/jadx/bin/jadx" "$@"; }

case "${1:-}" in
  decode)
    src=$2 out=$3 mode=${4:-smali}
    [ -f "$src" ] || die "APK tidak ditemukan: $src"
    flags=()
    [ "$mode" = smali ] && flags+=(-r)
    [ "$mode" = res ] && flags+=(-s)
    rm -rf "$out"
    apktool d -f "${flags[@]}" -o "$out" "$src"
    echo "✔ Dekompilasi selesai: $out"
    ;;
  java)
    src=$2 out=$3
    [ -f "$src" ] || die "APK tidak ditemukan: $src"
    rm -rf "$out"
    set +e
    jadx --no-res -j 2 --show-bad-code -d "$out" "$src" 2>&1 | tail -n 15
    set -e
    [ -d "$out/sources" ] || die "JADX tidak menghasilkan kode"
    echo "✔ Kode Java siap: $out/sources"
    ;;
  smali2java)
    src=$2 out=$3
    rm -rf "$out"
    jadx --no-res --show-bad-code -d "$out" "$src" 2>&1 | tail -n 10 || true
    f=$(find "$out" -name '*.java' | head -1)
    [ -n "$f" ] || die "tidak bisa mengubah smali ini ke Java"
    echo "##JAVA $f"
    ;;
  rebuild)
    dir=$2 out=$3
    [ -f "$dir/apktool.yml" ] || die "bukan folder hasil apktool: $dir"
    [ -f "$KEY" ] || die "kunci tanda tangan belum ada (pasang ulang APK Lab)"
    tmp=$(mktemp -d)
    trap 'rm -rf "$tmp"' EXIT
    echo "▶ 1/3 Merakit ulang (apktool)"
    aapt=()
    [ -x "$TOOLS/aapt2" ] && aapt=(-a "$TOOLS/aapt2")
    apktool b "${aapt[@]}" -f -o "$tmp/unsigned.apk" "$dir"
    echo "▶ 2/3 zipalign"
    "$TOOLS/zipalign" -p -f 4 "$tmp/unsigned.apk" "$tmp/aligned.apk"
    echo "▶ 3/3 Tanda tangan (v1+v2+v3)"
    mkdir -p "$(dirname "$out")"
    apksigner sign --ks "$KEY" --ks-pass pass:android --key-pass pass:android --min-sdk-version 21 --out "$out" "$tmp/aligned.apk"
    apksigner verify "$out" >/dev/null
    rm -f "$out.idsig"
    echo "##APK $out"
    echo "✔ APK baru siap"
    ;;
  *) die "perintah tidak dikenal" ;;
esac
