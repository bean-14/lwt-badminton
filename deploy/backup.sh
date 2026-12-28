#!/usr/bin/env bash
# ============================================================================
# 备份：MySQL 数据库 lwt_booking + 本地头像 uploads，输出到 deploy/backups/
# 用法（服务已启动时，在 deploy 目录内）：bash backup.sh
# 备份完成后请把 backups/ 里的文件下载到自己的电脑保存（见 DEPLOY.md）。
# ============================================================================
set -euo pipefail
cd "$(dirname "$0")"

TS="$(date +%Y%m%d_%H%M%S)"
mkdir -p backups
DB_FILE="backups/lwt_booking_${TS}.sql"
UPLOADS_FILE="backups/uploads_${TS}.tar.gz"

# 失败时清理不完整的文件
trap 'rm -f "$DB_FILE" "$UPLOADS_FILE"' ERR

echo "1/2 导出数据库 → $DB_FILE"
docker compose exec -T mysql sh -c 'exec mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 --single-transaction --routines --triggers lwt_booking' > "$DB_FILE"

echo "2/2 打包头像上传目录 → $UPLOADS_FILE"
docker compose exec -T backend tar czf - -C /app/uploads . > "$UPLOADS_FILE"

trap - ERR
echo "备份完成："
ls -lh "$DB_FILE" "$UPLOADS_FILE"
echo "提示：把 backups/ 里的文件下载到本地电脑保存；恢复方法见 DEPLOY.md。"
