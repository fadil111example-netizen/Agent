#!/bin/bash
# Memulihkan dpkg yang macet. Di proot, skrip postinst sebagian paket bisa gagal, lalu SEMUA apt berikutnya ikut error.
export DEBIAN_FRONTEND=noninteractive
if [ ! -x /usr/sbin/policy-rc.d ]; then printf '#!/bin/sh\nexit 101\n' > /usr/sbin/policy-rc.d; chmod +x /usr/sbin/policy-rc.d; fi
if out=$(dpkg --configure -a 2>&1); then exit 0; fi
echo "PERINGATAN: dpkg bermasalah, sedang dipulihkan. Pesan asli:"
echo "$out" | tail -n 15
for round in 1 2 3; do
  bad=$(dpkg-query -W -f='${db:Status-Abbrev}|${binary:Package}\n' 2>/dev/null | awk -F'|' 'substr($1,2,1)=="F" {print $2}')
  [ -n "$bad" ] || break
  for p in $bad; do
    f=/var/lib/dpkg/info/$p.postinst
    [ -f "$f" ] || f=/var/lib/dpkg/info/${p%%:*}.postinst
    if [ -f "$f" ]; then
      echo "PERINGATAN: postinst paket $p gagal di proot; dilewati (asli disimpan sebagai .nexus-bak)."
      [ -f "$f.nexus-bak" ] || cp "$f" "$f.nexus-bak"
      printf '#!/bin/sh\nexit 0\n' > "$f"
    fi
  done
  dpkg --configure -a 2>&1 | tail -n 10
done
apt-get -f install -y 2>&1 | tail -n 10
exit 0
