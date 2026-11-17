#!/usr/bin/env bash
# 备份：MySQL 全库 + 上传文件卷。用法：./scripts/backup.sh [备份目录，默认 ./backups]
# 保留最近 KEEP 份（默认 14），可通过环境变量 KEEP 修改。
set -euo pipefail
DIR="${1:-./backups}"; KEEP="${KEEP:-14}"
PW="${DB_PASSWORD:-chenglian123}"
TS="$(date +%Y%m%d-%H%M%S)"
mkdir -p "$DIR"
echo "[1/2] 导出数据库 chenglian ..."
docker exec chenglian-mysql sh -c "mysqldump -uroot -p'$PW' --single-transaction --routines --default-character-set=utf8mb4 chenglian" | gzip > "$DIR/db-$TS.sql.gz"
echo "[2/2] 打包上传文件 ..."
docker exec chenglian-backend tar czf - -C /data uploads > "$DIR/uploads-$TS.tar.gz"
ls -1t "$DIR"/db-*.sql.gz 2>/dev/null | tail -n +$((KEEP+1)) | xargs -r rm -f
ls -1t "$DIR"/uploads-*.tar.gz 2>/dev/null | tail -n +$((KEEP+1)) | xargs -r rm -f
echo "完成：$DIR/db-$TS.sql.gz  $DIR/uploads-$TS.tar.gz"
echo "定时备份示例（crontab -e）：0 2 * * * cd $(pwd) && ./scripts/backup.sh >> backups/backup.log 2>&1"
