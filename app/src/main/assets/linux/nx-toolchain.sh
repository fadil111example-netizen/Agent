#!/usr/bin/env bash
# Pemasang toolchain build Android di Linux lokal (Ubuntu). Pemakaian: nx-toolchain.sh jdk17|jdk21|sdk|ndk|cmake|gradle|apklab|python|node
set -euo pipefail

OPT=${NX_OPT:-/opt}
SDK=$OPT/android-sdk
TOOLS=$OPT/android-tools
APKLAB=$OPT/apklab
KEYDIR=${NX_KEYDIR:-/root/.nexus}
ARCH=$(uname -m)

step() { echo "##PROGRESS $1|$2"; }
die() { echo "GAGAL: $*"; exit 1; }

apt_need() {
  local miss=()
  for p in "$@"; do dpkg -s "$p" >/dev/null 2>&1 || miss+=("$p"); done
  [ ${#miss[@]} -eq 0 ] && return 0
  apt-get update
  apt-get install -y --no-install-recommends "${miss[@]}"
}

# fetch URL TUJUAN [SHA256] — unduhan bisa dilanjutkan, diverifikasi, dan tidak menyisakan berkas setengah jadi.
fetch() {
  local url=$1 out=$2 sum=${3:-}
  mkdir -p "$(dirname "$out")"
  if [ -f "$out" ] && [ -n "$sum" ] && echo "$sum  $out" | sha256sum -c - >/dev/null 2>&1; then return 0; fi
  curl -fsSL --retry 5 --retry-delay 3 --retry-all-errors -C - -o "$out.part" "$url" || { rm -f "$out.part"; curl -fsSL --retry 3 -o "$out.part" "$url"; }
  if [ -n "$sum" ]; then
    echo "$sum  $out.part" | sha256sum -c - >/dev/null 2>&1 || { rm -f "$out.part"; die "checksum tidak cocok untuk $url"; }
  fi
  mv -f "$out.part" "$out"
}

java_home() {
  local v=${1:-17} d
  for d in /usr/lib/jvm/java-"$v"-openjdk-*; do [ -x "$d/bin/javac" ] && { echo "$d"; return 0; }; done
  [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ] && { echo "$JAVA_HOME"; return 0; }
  return 1
}

jdk() {
  step 10 "Memasang OpenJDK $1"
  apt_need "openjdk-$1-jdk-headless"
  "$(java_home "$1")/bin/javac" -version
}

ensure_jdk() {
  java_home 17 >/dev/null 2>&1 || java_home 21 >/dev/null 2>&1 || jdk 17
  JAVA_HOME=$(java_home 17 || java_home 21)
  export JAVA_HOME
  export PATH="$JAVA_HOME/bin:$PATH"
}

# aapt2/aidl/zipalign resmi Google hanya x86_64; di HP arm64 dipakai build statis.
native_tools() {
  [ -x "$TOOLS/aapt2" ] && [ -x "$TOOLS/zipalign" ] && return 0
  local zip sum=""
  case "$ARCH" in
    aarch64|arm64) zip=android-sdk-tools-static-aarch64.zip; sum=db1cea2c4454d5f9c5a802646b2d1cf560b4ee7badbe23e51ab8e1881bb50fc2 ;;
    x86_64) zip=android-sdk-tools-static-x86_64.zip ;;
    *) die "arsitektur $ARCH belum didukung" ;;
  esac
  apt_need ca-certificates curl unzip
  fetch "https://github.com/lzhiyong/android-sdk-tools/releases/download/35.0.2/$zip" "$OPT/dl/$zip" "$sum"
  local t; t=$(mktemp -d)
  unzip -oq "$OPT/dl/$zip" -d "$t"
  mkdir -p "$TOOLS"
  cp -f "$t"/build-tools/* "$TOOLS"/
  cp -f "$t"/platform-tools/adb "$TOOLS"/ 2>/dev/null || true
  chmod +x "$TOOLS"/*
  rm -rf "$t" "$OPT/dl/$zip"
}

overlay_native() {
  [ "$ARCH" = x86_64 ] && return 0
  local bt f
  for bt in "$SDK"/build-tools/*/; do
    for f in aapt aapt2 aidl zipalign dexdump split-select; do
      [ -f "$TOOLS/$f" ] && cp -f "$TOOLS/$f" "$bt$f" && chmod +x "$bt$f"
    done
  done
  if [ -f "$TOOLS/adb" ] && [ -d "$SDK/platform-tools" ]; then cp -f "$TOOLS/adb" "$SDK/platform-tools/adb"; fi
}

sdk() {
  ensure_jdk
  apt_need ca-certificates curl unzip
  step 20 "Mengunduh Android command-line tools"
  local sm="$SDK/cmdline-tools/latest/bin/sdkmanager"
  if [ ! -x "$sm" ]; then
    fetch https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip "$OPT/dl/cmdline.zip" 2d2d50857e4eb553af5a6dc3ad507a17adf43d115264b1afc116f95c92e5e258
    local t; t=$(mktemp -d)
    unzip -oq "$OPT/dl/cmdline.zip" -d "$t"
    mkdir -p "$SDK/cmdline-tools"
    rm -rf "$SDK/cmdline-tools/latest"
    mv "$t/cmdline-tools" "$SDK/cmdline-tools/latest"
    rm -rf "$t" "$OPT/dl/cmdline.zip"
  fi
  step 35 "Menyetujui lisensi SDK"
  set +o pipefail
  yes | "$sm" --sdk_root="$SDK" --licenses >/dev/null 2>&1
  set -o pipefail
  step 45 "Memasang platform 34 + 35 dan build-tools 34"
  "$sm" --sdk_root="$SDK" "platforms;android-34" "platforms;android-35" "build-tools;34.0.0" "platform-tools" 2>&1 | tr '\r' '\n' | grep -vE '^\[|^$' || true
  [ -f "$SDK/platforms/android-34/android.jar" ] || die "platform android-34 tidak terpasang"
  step 80 "Memasang aapt2/aidl/zipalign native ($ARCH)"
  native_tools
  overlay_native
}

ndk() {
  local ver=28.2.13676358 dir="$SDK/ndk/28.2.13676358"
  [ "$ARCH" = aarch64 ] || die "NDK ini khusus arm64"
  apt_need ca-certificates curl xz-utils make
  step 10 "Mengunduh NDK r28c arm64 (± 130 MB)"
  local f="$OPT/dl/ndk-r28c.tar.xz"
  fetch https://github.com/HomuHomu833/android-ndk-custom/releases/download/r28/android-ndk-r28c-aarch64-linux-gnu.tar.xz "$f" b1cae6a315d57ba4f6e6b16b8aa16a7502881d3b7a4005cadd0c12303237fd14
  step 55 "Mengekstrak NDK $ver"
  local t; t=$(mktemp -d -p "$OPT/dl")
  tar -xJf "$f" -C "$t"
  rm -rf "$dir"; mkdir -p "$SDK/ndk"
  mv "$t"/android-ndk-* "$dir"
  rm -rf "$t" "$f"
  # Gradle/ndk-build mencari folder host "linux-x86_64".
  local p
  for p in "$dir/toolchains/llvm/prebuilt" "$dir/prebuilt" "$dir/shader-tools"; do
    [ -d "$p" ] || continue
    if [ ! -e "$p/linux-x86_64" ]; then
      local real; real=$(ls "$p" | grep -m1 '^linux-' || true)
      [ -n "$real" ] && ln -s "$real" "$p/linux-x86_64"
    fi
  done
  grep -q "Pkg.Revision" "$dir/source.properties" || die "isi NDK tidak dikenali"
}

cmake_pkg() {
  step 20 "Memasang CMake + Ninja"
  apt_need cmake ninja-build build-essential
  cmake --version | head -1
}

gradle_pkg() {
  local v=${1:-8.9}
  ensure_jdk
  apt_need ca-certificates curl unzip
  [ -x "$OPT/gradle/gradle-$v/bin/gradle" ] && return 0
  step 20 "Mengunduh Gradle $v"
  local url="https://services.gradle.org/distributions/gradle-$v-bin.zip" sum
  sum=$(curl -fsSL "$url.sha256") || die "versi Gradle $v tidak ditemukan"
  fetch "$url" "$OPT/dl/gradle-$v.zip" "$sum"
  mkdir -p "$OPT/gradle"
  unzip -oq "$OPT/dl/gradle-$v.zip" -d "$OPT/gradle"
  rm -f "$OPT/dl/gradle-$v.zip"
  chmod +x "$OPT/gradle/gradle-$v/bin/gradle"
}

apklab() {
  ensure_jdk
  apt_need ca-certificates curl unzip apksigner
  native_tools
  mkdir -p "$APKLAB" "$KEYDIR"
  step 35 "Mengunduh apktool 2.11.1"
  fetch https://github.com/iBotPeaches/Apktool/releases/download/v2.11.1/apktool_2.11.1.jar "$APKLAB/apktool.jar" 56d59c524fc764263ba8d345754d8daf55b1887818b15cd3b594f555d249e2db
  step 55 "Mengunduh JADX 1.5.1"
  fetch https://github.com/skylot/jadx/releases/download/v1.5.1/jadx-1.5.1.zip "$OPT/dl/jadx.zip" 12fd966431903b8e15c36e5007f19343475be7d8f2a55f082e7a929eeabc937e
  rm -rf "$APKLAB/jadx"; unzip -oq "$OPT/dl/jadx.zip" -d "$APKLAB/jadx"; rm -f "$OPT/dl/jadx.zip"
  chmod +x "$APKLAB/jadx/bin/jadx"
  step 85 "Membuat kunci tanda tangan"
  if [ ! -f "$KEYDIR/debug.keystore" ]; then
    keytool -genkeypair -keystore "$KEYDIR/debug.keystore" -storepass android -keypass android -alias nexus \
      -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Nexus APK Lab"
  fi
}

case "${1:-}" in
  jdk17) jdk 17 ;;
  jdk21) jdk 21 ;;
  sdk) sdk ;;
  ndk) ndk ;;
  cmake) cmake_pkg ;;
  gradle) gradle_pkg "${2:-8.9}" ;;
  apklab) apklab ;;
  python) step 30 "Memasang Python"; apt_need python3 python3-pip python3-venv ;;
  node) step 30 "Memasang Node.js"; apt_need nodejs npm ;;
  *) die "komponen tidak dikenal: ${1:-}" ;;
esac
step 99 "Selesai"
