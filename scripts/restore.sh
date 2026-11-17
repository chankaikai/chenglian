#!/usr/bin/env bash
# 恢复：./scripts/restore.sh backups/db-xxx.sql.gz [backups/uploads-xxx.tar.gz]
# 会覆盖现有数据！执行前会要求输入 yes 确认。
set -euo pipefail
DB="${1:?用法: restore.sh <db-*.sql.gz> [uploads-*.tar.gz]}"; UP="${2:-}"
PW="${DB_PASSWORD:-chenglian123}"
read -r -p "将覆盖当前数据库${UP:+和上传文件}，输入 yes 继续: " ok
[ "$ok" = "yes" ] || { echo "已取消"; exit 1; }
docker stop chenglian-backend >/dev/null
docker exec chenglian-mysql sh -c "mysql -uroot -p'$PW' -e 'DROP DATABASE IF EXISTS chenglian; CREATE DATABASE chenglian DEFAULT CHARSET utf8mb4 COLLATE utf8mb4_unicode_ci'"
gunzip -c "$DB" | docker exec -i chenglian-mysql sh -c "mysql -uroot -p'$PW' --default-character-set=utf8mb4 chenglian"
if [ -n "$UP" ]; then docker run --rm --volumes-from chenglian-backend -v "$(cd "$(dirname "$UP")" && pwd)":/b alpine sh -c "rm -rf /data/uploads/* && tar xzf /b/$(basename "$UP") -C /data"; fi
docker start chenglian-backend >/dev/null
echo "恢复完成，后端已重启（启动时 SchemaPatch 会自动补齐新版本字段）。"
