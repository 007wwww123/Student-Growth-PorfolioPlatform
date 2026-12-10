#!/usr/bin/env bash
# 存量档案回填：为「导入/建档时还没有物化逻辑」的历史档案补齐学籍主数据字段。
# 幂等：只补空缺、不覆盖已有值，可重复执行；已归档（LOCKED）档案自动跳过。
#
# 用法：
#   ADMIN_USER=admin ADMIN_PASSWORD='***' ./backfill-basic-fields.sh
#   TOKEN='<管理员令牌>' ./backfill-basic-fields.sh
#   SECTION=ALL ./backfill-basic-fields.sh    # SECTION=ALL 表示全部板块
set -euo pipefail

# 后端 context-path 为 /api，BASE_URL 需带 /api 后缀
BASE_URL="${BASE_URL:-http://127.0.0.1:8080/api}"
SECTION="${SECTION:-BASIC}"
PAGE_SIZE="${PAGE_SIZE:-200}"

if [[ -z "${TOKEN:-}" ]]; then
  : "${ADMIN_USER:?需要 TOKEN，或同时提供 ADMIN_USER 与 ADMIN_PASSWORD}"
  : "${ADMIN_PASSWORD:?需要 TOKEN，或同时提供 ADMIN_USER 与 ADMIN_PASSWORD}"
  LOGIN_BODY="$(python3 -c 'import json,sys; print(json.dumps({"username": sys.argv[1], "password": sys.argv[2]}))' \
    "$ADMIN_USER" "$ADMIN_PASSWORD")"
  TOKEN="$(curl -fsS -X POST "$BASE_URL/auth/login" \
    -H 'Content-Type: application/json' \
    --data-binary "$LOGIN_BODY" \
    | python3 -c 'import json,sys; print(json.load(sys.stdin)["data"]["token"])')"
  echo "==> 已用 $ADMIN_USER 登录"
fi

QUERY="?pageSize=$PAGE_SIZE"
if [[ "$SECTION" != "ALL" ]]; then
  QUERY="?section=$SECTION&pageSize=$PAGE_SIZE"
fi

echo "==> 回填 section=$SECTION pageSize=$PAGE_SIZE"
curl -fsS -X POST "$BASE_URL/admin/maintenance/profile-materialize/backfill$QUERY" \
  -H "Authorization: Bearer $TOKEN" | python3 -m json.tool
