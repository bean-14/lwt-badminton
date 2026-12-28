#!/usr/bin/env bash
# ============================================================================
# 生成部署用的 .env（随机数据库/Redis/RabbitMQ 密码 + 随机 JWT 密钥）
#
# 用法（在服务器上，deploy 目录内）：
#   bash init-env.sh http://你的公网IP
#   bash init-env.sh https://你的域名
#
# 参数 = 以后浏览器地址栏里网址的“协议 + 主机 + 端口”（不带末尾斜杠），
#        会写入 CORS_ALLOWED_ORIGINS；填错会导致登录等 POST 请求被后端拒绝。
# 已存在 .env 时不会覆盖（避免把数据库密码改掉导致连不上旧数据）。
# ============================================================================
set -euo pipefail
cd "$(dirname "$0")"

ORIGIN="${1:-}"
if [ -z "$ORIGIN" ]; then
  echo "用法: bash init-env.sh <访问地址>"
  echo "  例: bash init-env.sh http://123.45.67.89"
  echo "  例: bash init-env.sh http://123.45.67.89:8080"
  echo "  例: bash init-env.sh https://lwt.example.com"
  exit 1
fi

# 去掉末尾斜杠，Origin 不能带路径
while [ "${ORIGIN%/}" != "$ORIGIN" ]; do ORIGIN="${ORIGIN%/}"; done

case "$ORIGIN" in
  http://*|https://*) ;;
  *)
    echo "参数必须以 http:// 或 https:// 开头，例如: bash init-env.sh http://123.45.67.89"
    exit 1
    ;;
esac

if [ -e .env ]; then
  echo "检测到已存在的 .env；为避免覆盖密码，本脚本不会修改它。"
  echo "要改端口/域名请用编辑器改 .env（例如: nano .env）。"
  echo "若确实要全部重新生成：先确认这是全新部署（旧数据不要了），再删除 .env 后重跑。"
  exit 1
fi

if ! command -v openssl >/dev/null 2>&1; then
  echo "缺少 openssl，请先执行: apt-get update && apt-get install -y openssl"
  exit 1
fi

rand_hex() { openssl rand -hex "$1"; }

cat > .env <<EOF
# 由 init-env.sh 于 $(date '+%Y-%m-%d %H:%M:%S') 生成
# 含真实密码，切勿提交到 Git、不要发给别人。修改后执行 docker compose up -d 生效。
MYSQL_ROOT_PASSWORD=$(rand_hex 24)
MYSQL_USER=lwt
MYSQL_PASSWORD=$(rand_hex 24)
REDIS_PASSWORD=$(rand_hex 24)
RABBITMQ_USER=lwt
RABBITMQ_PASSWORD=$(rand_hex 24)
JWT_SECRET=$(rand_hex 32)
CORS_ALLOWED_ORIGINS=$ORIGIN
JWT_EXPIRATION=86400000
MQ_CONSUME_DLQ=false
HTTP_PORT=80
BACKEND_MEM_LIMIT=768m
EOF

chmod 600 .env

echo "已生成 $(pwd)/.env （随机密码 + 随机 JWT 密钥，文件权限 600）"
echo "CORS_ALLOWED_ORIGINS=$ORIGIN"
echo "下一步: docker compose up -d --build"
