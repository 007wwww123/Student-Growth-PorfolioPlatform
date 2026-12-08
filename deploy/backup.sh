#!/usr/bin/env bash
# 每日备份：MySQL 全库 + 附件/导出目录，保留 14 天
# 用法：chmod +x /opt/growth/backup.sh && /opt/growth/backup.sh
# 定时：0 2 * * * /opt/growth/backup.sh >> /var/log/growth-backup.log 2>&1
set -euo pipefail

BASE="/opt/growth"
KEEP_DAYS="${KEEP_DAYS:-14}"
STAMP="$(date +%Y%m%d-%H%M)"
mkdir -p "$BASE/backups"

echo "==> $(date '+%F %T') 开始备份"

# 1) 数据库：--single-transaction 不锁表，导出期间业务可写
docker exec growth-mysql sh -c \
  'exec mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction --quick --routines --triggers --default-character-set=utf8mb4 "${MYSQL_DATABASE:-student_growth}"' \
  | gzip -9 > "$BASE/backups/db-$STAMP.sql.gz"

# 2) 附件与导出文件（含学生上传的证明材料）
tar -czf "$BASE/backups/files-$STAMP.tar.gz" -C "$BASE/data" files export

# 3) 清理过期备份
find "$BASE/backups" -type f -name '*.gz' -mtime +"$KEEP_DAYS" -delete

echo "==> 完成，当前备份："
ls -lh "$BASE/backups" | tail -n 5

# 可选：上传到 OSS（先安装 ossutil 并配置 AK）
# ossutil cp -r "$BASE/backups/" oss://your-bucket/growth-backup/ --update
