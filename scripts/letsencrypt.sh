#!/usr/bin/env bash
# 用 Let's Encrypt 申请/续期免费正式证书（需要：域名已解析到本服务器；80 端口可从外网访问）。
# 用法：./scripts/letsencrypt.sh 你的域名 你的邮箱      续期：再运行一次同样的命令（建议每 60 天一次）
# 过程中前端容器会停止约 1 分钟（申请证书要占用 80 端口），之后自动重新启动。
set -euo pipefail
DOMAIN="${1:?用法: letsencrypt.sh <域名> <邮箱>}"; EMAIL="${2:?用法: letsencrypt.sh <域名> <邮箱>}"
COMPOSE="${COMPOSE:-docker compose -p scm}"
mkdir -p certs/le
$COMPOSE stop frontend
docker run --rm -p 80:80 -v "$PWD/certs/le:/etc/letsencrypt" certbot/certbot certonly --standalone \
  -d "$DOMAIN" -m "$EMAIL" --agree-tos --non-interactive
cp -L "certs/le/live/$DOMAIN/fullchain.pem" certs/fullchain.pem
cp -L "certs/le/live/$DOMAIN/privkey.pem" certs/privkey.pem
$COMPOSE up -d frontend
echo "完成。建议在 .env 里加 FORCE_HTTPS=1，让 http 自动跳转到 https。"
echo "续期 crontab 示例：0 4 1 */2 * cd $(pwd) && ./scripts/letsencrypt.sh $DOMAIN $EMAIL >> certs/renew.log 2>&1"
