#!/bin/sh
# 首次启动（或访问地址变化时）生成自签名 HTTPS 证书，保存在持久卷里，之后重启不再变化。
set -e
D=/etc/nginx/certs
mkdir -p "$D"

# 强制 HTTPS：80 端口一律跳转到 443（需要已经配好正式证书，否则浏览器会提示证书不受信任）
if [ "$FORCE_HTTPS" = "1" ]; then
  echo 'return 301 https://$host$request_uri;' > /etc/nginx/scm-http.inc
fi

# 正式证书：把 fullchain.pem 和 privkey.pem 放到项目的 certs/ 目录，每次启动都会优先使用它们（证书续期后重启前端容器即可生效）
C=/etc/nginx/custom-certs
if [ -s "$C/fullchain.pem" ] && [ -s "$C/privkey.pem" ]; then
  cp "$C/fullchain.pem" "$D/scm.crt"; cp "$C/privkey.pem" "$D/scm.key"
  echo "custom" > "$D/host.txt"
  echo "[scm] 已使用 certs/ 目录里的正式证书"
  exit 0
fi
if [ ! -f "$D/scm.crt" ] || [ "$(cat "$D/host.txt" 2>/dev/null)" != "$PUBLIC_HOST" ]; then
  SAN="DNS:localhost,IP:127.0.0.1"
  if [ -n "$PUBLIC_HOST" ]; then
    if echo "$PUBLIC_HOST" | grep -Eq '^[0-9.]+$'; then SAN="$SAN,IP:$PUBLIC_HOST"; else SAN="$SAN,DNS:$PUBLIC_HOST"; fi
  fi
  openssl req -x509 -nodes -newkey rsa:2048 -days 825 -keyout "$D/scm.key" -out "$D/scm.crt" \
    -subj "/CN=SupplyFlow" -addext "subjectAltName=$SAN" >/dev/null 2>&1
  echo "$PUBLIC_HOST" > "$D/host.txt"
  echo "[scm] 已生成自签名证书，SAN=$SAN"
fi
