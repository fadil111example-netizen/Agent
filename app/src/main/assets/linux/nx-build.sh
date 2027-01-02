#!/usr/bin/env bash
# nx-build.sh FOLDER_PROYEK AKSI(debug|release|clean|run) JDK(17|21)
set -euo pipefail
OPT=${NX_OPT:-/opt}
SDK=$OPT/android-sdk
PROJ=${1:?folder proyek}
ACTION=${2:-debug}
JDKV=${3:-17}
ARCH=$(uname -m)
HERE=$(cd "$(dirname "$0")" && pwd)

die() { echo "GAGAL: $*"; exit 1; }
# Tanpa terminal, masukan langsung EOF supaya input()/readLine()/Scanner tidak menggantung.
[ -t 0 ] || exec </dev/null
[ -d "$PROJ" ] || die "folder tidak ditemukan: $PROJ"
PROJ=$(cd "$PROJ" && pwd)

gradle_project() { [ -f "$PROJ/settings.gradle.kts" ] || [ -f "$PROJ/settings.gradle" ] || [ -f "$PROJ/build.gradle.kts" ] || [ -f "$PROJ/build.gradle" ]; }

if ! gradle_project; then
  cd "$PROJ"
  [ "$ACTION" = clean ] && { echo "Tidak ada yang perlu dibersihkan."; exit 0; }
  if [ -f main.py ]; then command -v python3 >/dev/null || die "Python belum dipasang (Studio → Toolchain)"; exec python3 main.py; fi
  if [ -f index.js ]; then command -v node >/dev/null || die "Node.js belum dipasang (Studio → Toolchain)"; exec node index.js; fi
  if [ -f Main.java ]; then command -v java >/dev/null || die "JDK belum dipasang (Studio → Toolchain)"; exec java Main.java; fi
  if [ -f main.cpp ]; then command -v g++ >/dev/null || die "CMake/g++ belum dipasang (Studio → Toolchain)"; g++ -std=c++17 -O2 main.cpp -o /tmp/nx-run && exec /tmp/nx-run; fi
  die "jenis proyek tidak dikenali (butuh Gradle, main.py, index.js, Main.java, atau main.cpp)"
fi

JH=""
for d in /usr/lib/jvm/java-"$JDKV"-openjdk-*; do [ -x "$d/bin/javac" ] && JH=$d; done
[ -z "$JH" ] && [ -n "${JAVA_HOME:-}" ] && JH=$JAVA_HOME
[ -x "$JH/bin/javac" ] || die "JDK $JDKV belum dipasang (Studio → Toolchain)"
export JAVA_HOME=$JH PATH="$JH/bin:$PATH"

ANDROID=0
if grep -rqsE 'com\.android\.(application|library)|libs\.plugins\.android' "$PROJ"/*.gradle* "$PROJ"/*/*.gradle* "$PROJ"/gradle/*.toml; then ANDROID=1; fi
if [ "$ANDROID" = 1 ]; then
  [ -d "$SDK/platforms" ] || die "Android SDK belum dipasang (Studio → Toolchain)"
  export ANDROID_HOME=$SDK ANDROID_SDK_ROOT=$SDK
fi

if [ "$ANDROID" = 1 ] && [ "$ACTION" != clean ]; then
  if grep -rqsE 'externalNativeBuild|ndkVersion' "$PROJ"/*.gradle* "$PROJ"/*/*.gradle*; then
    ls "$SDK"/ndk/*/source.properties >/dev/null 2>&1 || die "proyek ini butuh NDK (Studio → Toolchain → NDK)"
    [ "$ARCH" = x86_64 ] || command -v ninja >/dev/null || die "proyek native butuh CMake (Studio → Toolchain → CMake)"
  fi
  # Build-tools yang diunduh otomatis oleh Gradle berisi biner x86: ganti dengan versi arm64.
  if [ "$ARCH" != x86_64 ] && [ -d "$OPT/android-tools" ]; then
    for bt in "$SDK"/build-tools/*/; do
      for f in aapt aapt2 aidl zipalign; do [ -f "$OPT/android-tools/$f" ] && cp -f "$OPT/android-tools/$f" "$bt$f"; done
    done
  fi
fi

# Bangun di penyimpanan Linux: /sdcard tidak mendukung symlink / izin eksekusi yang dibutuhkan Gradle & NDK.
KEY=$(printf '%s' "$PROJ" | sha256sum | cut -c1-16)
WORK=${NX_WORK:-/root/nexus-build}/$KEY
mkdir -p "$WORK"
# Sinkron inkremental: hanya berkas yang ukuran/waktunya berubah yang disalin, yang terhapus dibuang.
manifest() {
  (cd "$1" && find . \( -name .git -o -name .gradle -o -name .nexus-out -o -name .nexus-trash -o -name .cxx \
    -o \( -name build -type d ! -path '*/src/*' \) \) -prune -o \( -type f -o -type l \) ! -name local.properties -printf '%s %T@ %p\n') | LC_ALL=C sort
}
STATE="$WORK.manifest"
[ -f "$WORK/.nx-synced" ] || rm -f "$STATE"
touch "$WORK/.nx-synced"
NEW=$(mktemp)
manifest "$PROJ" > "$NEW"
touch "$STATE"
LC_ALL=C comm -13 "$STATE" "$NEW" | cut -d' ' -f3- > "$NEW.changed"
# Berkas yang ada di salinan kerja tetapi sudah tidak ada di proyek.
(cd "$WORK" && find . -path '*/src/*' -type f ! -name .nx-synced ! -path '*/build/*' 2>/dev/null; cut -d' ' -f3- "$STATE") | LC_ALL=C sort -u > "$NEW.old"
cut -d' ' -f3- "$NEW" | LC_ALL=C sort -u > "$NEW.cur"
LC_ALL=C comm -23 "$NEW.old" "$NEW.cur" | while IFS= read -r f; do rm -f -- "$WORK/$f"; done
COUNT=$(wc -l < "$NEW.changed")
echo "▶ Sinkron: $COUNT berkas berubah"
if [ "$COUNT" -gt 0 ]; then tar -C "$PROJ" -cf - -T "$NEW.changed" | tar -C "$WORK" -xf -; fi
mv -f "$NEW" "$STATE"
rm -f "$NEW.changed" "$NEW.old" "$NEW.cur"

GV=""
[ -f "$WORK/gradle/wrapper/gradle-wrapper.properties" ] && \
  GV=$(sed -n 's/.*gradle-\([0-9][0-9.]*\(-rc-[0-9]*\)\?\)-\(bin\|all\)\.zip.*/\1/p' "$WORK/gradle/wrapper/gradle-wrapper.properties" | head -1)
GV=${GV:-8.9}
GRADLE="$OPT/gradle/gradle-$GV/bin/gradle"
if [ ! -x "$GRADLE" ]; then
  echo "▶ Gradle $GV belum ada, mengunduh otomatis"
  bash "$HERE/nx-toolchain.sh" gradle "$GV"
fi

[ "$ANDROID" = 1 ] && printf 'sdk.dir=%s\n' "$SDK" > "$WORK/local.properties"
if [ "$ANDROID" = 1 ] && command -v cmake >/dev/null && command -v ninja >/dev/null; then echo "cmake.dir=/usr" >> "$WORK/local.properties"; fi

MEM=$(awk '/MemTotal/ {m=int($2/1024*0.35); if (m<768) m=768; if (m>2048) m=2048; print m}' /proc/meminfo 2>/dev/null || echo 1536)
export GRADLE_USER_HOME=${NX_GRADLE_HOME:-/root/.gradle}
mkdir -p "$GRADLE_USER_HOME"
PROPS="$GRADLE_USER_HOME/gradle.properties"
touch "$PROPS"
sed -i '/# >>> nexus >>>/,/# <<< nexus <<</d' "$PROPS"
{
  echo "# >>> nexus >>>"
  echo "org.gradle.jvmargs=-Xmx${MEM}m -Dfile.encoding=UTF-8"
  echo "org.gradle.daemon=false"
  echo "org.gradle.parallel=false"
  echo "org.gradle.workers.max=2"
  echo "org.gradle.vfs.watch=false"
  echo "kotlin.compiler.execution.strategy=in-process"
  if [ "$ARCH" != x86_64 ] && [ -x "$OPT/android-tools/aapt2" ]; then echo "android.aapt2FromMavenOverride=$OPT/android-tools/aapt2"; fi
  echo "# <<< nexus <<<"
} >> "$PROPS"

APP=0
[ "$ANDROID" = 1 ] && APP=1
case "$ACTION" in
  debug) if [ $APP = 1 ]; then TASK=assembleDebug; else TASK=build; fi ;;
  release) if [ $APP = 1 ]; then TASK=assembleRelease; else TASK=build; fi ;;
  run) if [ $APP = 1 ]; then TASK=assembleDebug; else TASK=run; fi ;;
  clean) TASK=clean ;;
  task:*) TASK=${ACTION#task:}; case "$TASK" in -*) die "nama tugas tidak sah" ;; esac ;;
  *) die "aksi tidak dikenal: $ACTION" ;;
esac

cd "$WORK"
echo "▶ Gradle $GV · JDK $("$JH/bin/javac" -version 2>&1 | awk '{print $2}') · tugas: $TASK"
# Di terminal: program konsol dijalankan tanpa filter agar prompt dan input tampil langsung.
if [ -t 0 ] && [ "$APP" = 0 ] && [ "$ACTION" = run ]; then
  exec "$GRADLE" run --no-daemon --console=plain --quiet
fi
set +e
"$GRADLE" "$TASK" --no-daemon --build-cache --console=plain --warning-mode=none 2>&1 \
  | sed -u "s#$WORK#$PROJ#g" | grep --line-buffered -vE '^\s+at (org\.gradle|java\.base|jdk\.|org\.jetbrains|com\.android\.build)'
RC=${PIPESTATUS[0]}
set -e
[ "$RC" = 0 ] || exit "$RC"

if [ "$APP" = 1 ] && [ "$ACTION" != clean ]; then
  mkdir -p "$PROJ/.nexus-out"
  N=0
  VARIANT=debug
  case "$ACTION" in release|*Release*) VARIANT=release ;; esac
  while IFS= read -r apk; do
    cp -f "$apk" "$PROJ/.nexus-out/"
    echo "##APK $PROJ/.nexus-out/$(basename "$apk")"
    N=$((N+1))
  done < <(find "$WORK" -path "*/build/outputs/apk/*$VARIANT*" -name '*.apk' $([[ $ACTION == task:* ]] && echo "-newer $STATE"))
  [ $N -gt 0 ] || echo "Selesai, tetapi tidak ada APK (proyek library?)."
fi
echo "✔ BUILD SUKSES"
