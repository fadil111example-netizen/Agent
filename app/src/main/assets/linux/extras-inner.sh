#!/bin/bash
# Alat tambahan REA. Dijalankan DI DALAM Ubuntu proot. Aman dijalankan ulang.
D=/root/.acs-extras; mkdir -p "$D"
export DEBIAN_FRONTEND=noninteractive HOME=/root
ARCH=$(uname -m)
step() { echo "##PROGRESS $1|$2"; }
warn() { echo "PERINGATAN: $*"; }
fail() { echo "GAGAL: $*"; exit 1; }
APT="apt-get -o DPkg::Lock::Timeout=180"
have() { dpkg-query -W -f='${Status}' "$1" 2>/dev/null | grep -q 'install ok installed'; }
# Berhasil ditentukan oleh status paket, bukan kode keluar apt. Pesan error asli ditampilkan.
apt_one() {
  local p=$1 try
  for try in 1 2; do
    $APT install -y --no-install-recommends "$p" >"$D/apt.log" 2>&1
    have "$p" && return 0
    bash /opt/nexus-src/apt-repair.sh
    have "$p" && return 0
  done
  warn "paket $p gagal: $(grep -E '^(E:|dpkg: error)' "$D/apt.log" | head -n3 | tr '\n' ' ' | cut -c1-260)"
  return 1
}
dl() { curl -fL -sS --retry 5 --retry-delay 3 --retry-all-errors -C - -o "$2" "$1"; }
asset() { # repo, regex nama berkas
  curl -fsSL --retry 3 "https://api.github.com/repos/$1/releases/latest" 2>/dev/null \
    | jq -r --arg re "$2" '.assets[] | select(.name | test($re)) | .browser_download_url' | head -n1
}

step 4 "Memulihkan dan memperbarui daftar paket"
bash /opt/nexus-src/apt-repair.sh
$APT update || fail "apt-get update gagal (cek internet)"
echo "wireshark-common wireshark-common/install-setuid boolean false" | debconf-set-selections 2>/dev/null || true

step 8 "Paket dasar"
for P in ca-certificates curl xz-utils procps jq git unzip zip file python3 python3-pip python3-venv python3-dev libffi-dev libssl-dev make g++ cmake meson ninja-build pkg-config; do apt_one "$P"; done

step 20 "Alat analisis (apt)"
for P in default-jre-headless binutils gdb lldb wabt tshark sigrok-cli binwalk rtl-433 apktool apksigner zipalign adb; do
  echo "  - $P"; apt_one "$P"
done

step 45 "Paket Python"
for PY in pwntools mitmproxy unblob frida-tools; do
  echo "  - $PY"
  pip3 show "$PY" >/dev/null 2>&1 && continue
  pip3 install --break-system-packages --ignore-installed -q "$PY" >"$D/pip_$PY.log" 2>&1 \
    || warn "pip $PY gagal: $(grep -iE 'error|no matching' "$D/pip_$PY.log" | tail -n1 | cut -c1-200)"
done

step 55 "Rizin (di-build dari sumber resmi, 10-30 menit)"
if ! rizin -v >/dev/null 2>&1; then
  SRC=$(asset rizinorg/rizin '^rizin-src-.*\.tar\.xz$')
  if [ -n "$SRC" ] && dl "$SRC" /tmp/rizin-src.tar.xz; then
    rm -rf /tmp/rizin-src && mkdir -p /tmp/rizin-src && tar -xf /tmp/rizin-src.tar.xz -C /tmp/rizin-src --strip-components=1
    : > "$D/rizin_build.log"
    # Laporan tiap 30 detik agar pemasangan tidak terlihat diam.
    ( T=0; while sleep 30; do T=$((T+30))
        N=$(grep -oE '^\[[0-9]+/[0-9]+\]' "$D/rizin_build.log" | tail -n1 | tr -d '[]')
        if [ -n "$N" ]; then
          echo "##PROGRESS $((55 + 12 * ${N%/*} / ${N#*/}))|Meng-compile Rizin: file $N, sudah $((T/60)) menit $((T%60)) detik"
        else echo "  Menyiapkan build Rizin, sudah $((T/60)) menit $((T%60)) detik"; fi
      done ) &
    HB=$!
    if ( cd /tmp/rizin-src && meson setup build --prefix=/opt/rizin -Dbuildtype=release >"$D/rizin_build.log" 2>&1 \
         && ninja -C build -j2 >>"$D/rizin_build.log" 2>&1 && ninja -C build install >>"$D/rizin_build.log" 2>&1 ); then
      for B in rizin rz-bin rz-asm rz-hash rz-diff rz-find rz-ax; do [ -x "/opt/rizin/bin/$B" ] && ln -sfn "/opt/rizin/bin/$B" "/usr/local/bin/$B"; done
      find /opt/rizin -name 'librz_*.so*' -printf '%h\n' | sort -u > /etc/ld.so.conf.d/rizin.conf; ldconfig
    else
      warn "build rizin gagal:"; grep -iE 'error' "$D/rizin_build.log" | head -n5
    fi
    kill "$HB" 2>/dev/null
    rm -rf /tmp/rizin-src /tmp/rizin-src.tar.xz
  else warn "sumber rizin tidak bisa diunduh."; fi
fi

step 68 "JADX dan Apktool versi terbaru"
JADX=""
[ -x /opt/jadx-cli/bin/jadx ] || JADX=$(asset skylot/jadx '^jadx-[0-9.]+\.zip$')
if [ -x /opt/jadx-cli/bin/jadx ]; then ln -sfn /opt/jadx-cli/bin/jadx /usr/local/bin/jadx
elif [ -n "$JADX" ] && dl "$JADX" /tmp/jadx.zip; then
  rm -rf /opt/jadx-cli && mkdir -p /opt/jadx-cli && unzip -q /tmp/jadx.zip -d /opt/jadx-cli && chmod +x /opt/jadx-cli/bin/jadx && ln -sfn /opt/jadx-cli/bin/jadx /usr/local/bin/jadx
else warn "jadx gagal diunduh."; fi
rm -f /tmp/jadx.zip
mkdir -p /opt/apktool
AT=""
[ -f /opt/apktool/apktool.jar ] || AT=$(asset iBotPeaches/Apktool '^apktool_[0-9.]+\.jar$')
if [ -f /opt/apktool/apktool.jar ]; then :
elif [ -n "$AT" ] && dl "$AT" /opt/apktool/apktool.new && unzip -tq /opt/apktool/apktool.new >/dev/null 2>&1; then
  mv /opt/apktool/apktool.new /opt/apktool/apktool.jar
  printf '#!/bin/sh\nexec java -jar /opt/apktool/apktool.jar "$@"\n' > /usr/local/bin/apktool; chmod +x /usr/local/bin/apktool
else rm -f /opt/apktool/apktool.new; warn "apktool terbaru gagal diunduh; memakai versi apt."; fi

step 74 "Vineflower"
VF=""
[ -f /opt/vineflower/vineflower.jar ] || VF=$(asset Vineflower/vineflower '^vineflower-[0-9.]+\.jar$')
if [ -f /opt/vineflower/vineflower.jar ]; then :
elif [ -n "$VF" ] && mkdir -p /opt/vineflower && dl "$VF" /opt/vineflower/vineflower.new; then
  mv /opt/vineflower/vineflower.new /opt/vineflower/vineflower.jar
  printf '#!/bin/sh\nexec java -jar /opt/vineflower/vineflower.jar "$@"\n' > /usr/local/bin/vineflower; chmod +x /usr/local/bin/vineflower
else warn "vineflower gagal diunduh."; fi

step 78 "ILSpy (.NET)"
if apt_one dotnet-sdk-8.0; then
  export DOTNET_GCHeapHardLimit=0x20000000 DOTNET_CLI_TELEMETRY_OPTOUT=1
  [ -x /opt/dotnet-tools/ilspycmd ] || dotnet tool install ilspycmd --tool-path /opt/dotnet-tools --version 9.1.0.7988 >"$D/ilspy.log" 2>&1 \
    || warn "ilspycmd gagal: $(tail -n2 "$D/ilspy.log" | tr '\n' ' ' | cut -c1-200)"
  if [ -x /opt/dotnet-tools/ilspycmd ]; then
    printf '#!/bin/sh\nexport DOTNET_GCHeapHardLimit=0x20000000 DOTNET_ROLL_FORWARD=Major\nexec /opt/dotnet-tools/ilspycmd "$@"\n' > /usr/local/bin/ilspycmd; chmod +x /usr/local/bin/ilspycmd
  fi
fi

step 85 "Chromium"
export PLAYWRIGHT_BROWSERS_PATH=/opt/playwright
if [ -x /usr/local/bin/chromium ]; then :
elif pip3 install --break-system-packages --ignore-installed -q playwright >"$D/pw.log" 2>&1 \
   && python3 -m playwright install --with-deps chromium >>"$D/pw.log" 2>&1; then
  CH=$(find /opt/playwright -type f -name chrome -path '*chrome-linux*' | head -n1)
  if [ -n "$CH" ]; then printf '#!/bin/sh\nexec "%s" --no-sandbox --headless=new "$@"\n' "$CH" > /usr/local/bin/chromium; chmod +x /usr/local/bin/chromium; fi
else warn "chromium gagal: $(grep -iE 'error|fail' "$D/pw.log" | tail -n1 | cut -c1-200)"; fi

step 92 "Wakaru"
[ -s /root/.nvm/nvm.sh ] && . /root/.nvm/nvm.sh
command -v npm >/dev/null 2>&1 || apt_one npm
command -v wakaru >/dev/null 2>&1 || npm install -g @wakaru/cli >"$D/wakaru.log" 2>&1 || warn "wakaru gagal: $(tail -n1 "$D/wakaru.log" | cut -c1-160)"

step 95 "Kuna"
if ! /opt/kuna/kuna --version >/dev/null 2>&1; then
  pick() { # tag API
    curl -fsSL --retry 3 "https://api.github.com/repos/Noelo-Lab/kuna/releases/$1" 2>/dev/null \
      | jq -r '.assets[].browser_download_url' | grep -i linux | grep -Ei 'aarch64|arm64' | grep -Eiv 'specs|ghidra|sha256' | head -n1
  }
  KU=$(pick tags/v1.1000); [ -n "$KU" ] || KU=$(pick latest)
  rm -rf /tmp/kuna && mkdir -p /tmp/kuna /opt/kuna
  if [ -n "$KU" ] && dl "$KU" "/tmp/kuna/${KU##*/}"; then
    case "$KU" in
      *.zip) unzip -q "/tmp/kuna/${KU##*/}" -d /tmp/kuna/x ;;
      *.tar.*|*.tgz) mkdir -p /tmp/kuna/x && tar -xf "/tmp/kuna/${KU##*/}" -C /tmp/kuna/x ;;
      *) mkdir -p /tmp/kuna/x && cp "/tmp/kuna/${KU##*/}" /tmp/kuna/x/kuna ;;
    esac
    BIN=$(find /tmp/kuna/x -type f -name kuna | head -n1)
    [ -n "$BIN" ] && install -m 755 "$BIN" /opt/kuna/kuna
  fi
  rm -rf /tmp/kuna
  if /opt/kuna/kuna --version >/dev/null 2>&1; then ln -sfn /opt/kuna/kuna /usr/local/bin/kuna
  else warn "kuna gagal dipasang (rilis: ${KU:-tidak ditemukan})."; rm -f /opt/kuna/kuna; fi
fi

install -m 755 /opt/nexus-src/nexus-doctor.sh /usr/local/bin/nexus-doctor
step 97 "Memeriksa hasil"
nexus-doctor
echo "##PROGRESS 100|Selesai. Lihat daftar di atas."
