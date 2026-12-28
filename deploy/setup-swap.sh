#!/usr/bin/env bash
# ============================================================================
# 给 2 核 2G 小内存服务器加 swap（用系统盘上的一个文件充当“应急内存”）
#
# 用法（用 root 跑，在 deploy 目录内）：
#   bash setup-swap.sh          # 默认创建 2G swap
#   bash setup-swap.sh 4        # 想大一点也可以传 4（G）
#
# 效果：创建 /swapfile、立即启用、写入 /etc/fstab（重启后仍然生效）。
# 已经有 swap 的机器不会重复创建（脚本会直接退出并显示现状）。
# 如果之后内存还紧张：可装 swapon 查看，用 docker stats 看谁占得多。
# ============================================================================
set -euo pipefail

SIZE_GB="${1:-2}"
SWAP_FILE="/swapfile"

if [ "$(id -u)" -ne 0 ]; then
  echo "请用 root 运行（或 sudo bash setup-swap.sh）"
  exit 1
fi

if swapon --show=NAME --noheadings 2>/dev/null | grep -q .; then
  echo "系统已经有 swap，不再重复创建："
  swapon --show
  exit 0
fi

if [ -e "$SWAP_FILE" ]; then
  echo "$SWAP_FILE 已存在但不是启用中的 swap；为避免误删，请先手动确认后再处理。"
  exit 1
fi

echo "创建 ${SIZE_GB}G 的 swap 文件 $SWAP_FILE ..."
if ! fallocate -l "${SIZE_GB}G" "$SWAP_FILE" 2>/dev/null; then
  # 某些文件系统不支持 fallocate，退回 dd（慢一些但通用）
  dd if=/dev/zero of="$SWAP_FILE" bs=1M count=$((SIZE_GB * 1024)) status=progress
fi
chmod 600 "$SWAP_FILE"
mkswap "$SWAP_FILE" >/dev/null
swapon "$SWAP_FILE"

if ! grep -q "^${SWAP_FILE}[[:space:]]" /etc/fstab; then
  echo "${SWAP_FILE} none swap sw 0 0" >> /etc/fstab
fi

# 降低换出倾向：内存够用时尽量用内存，吃紧时才用 swap
mkdir -p /etc/sysctl.d
cat > /etc/sysctl.d/99-lwt-swap.conf <<'EOF'
vm.swappiness=20
EOF
sysctl -q -p /etc/sysctl.d/99-lwt-swap.conf || true

echo "完成。当前内存/交换空间："
free -h
