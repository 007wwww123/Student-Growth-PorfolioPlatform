#!/usr/bin/env bash
# 轻量应用服务器初始化（Ubuntu 22.04 / 24.04）
# 幂等：重复执行不会重复加 swap 或重装 Docker
# 用法：bash /opt/growth/bootstrap.sh
set -euo pipefail

if [ "$(id -u)" -ne 0 ]; then
  echo "请用 root 执行：sudo bash $0" >&2
  exit 1
fi

echo "==> 1/5 设置时区 Asia/Shanghai"
timedatectl set-timezone Asia/Shanghai

echo "==> 2/5 配置 2G swap（低内存保命，不是常规资源）"
if ! swapon --show | grep -q '/swapfile'; then
  fallocate -l 2G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
else
  echo "    swap 已存在，跳过"
fi
sysctl -w vm.swappiness=10 >/dev/null
grep -q '^vm.swappiness' /etc/sysctl.conf || echo 'vm.swappiness=10' >> /etc/sysctl.conf

echo "==> 3/5 安装 Docker（阿里云镜像源）"
if ! command -v docker >/dev/null 2>&1; then
  command -v curl >/dev/null 2>&1 || { apt-get update && apt-get install -y curl ca-certificates; }
  curl -fsSL https://get.docker.com | sh -s -- --mirror Aliyun
fi
systemctl enable --now docker >/dev/null
docker --version
docker compose version

# Docker Hub 在国内经常拉不动，用阿里云容器镜像服务的加速地址
# 获取：控制台 → 容器镜像服务 ACR → 镜像工具 → 镜像加速器（免费）
# 用法：DOCKER_MIRROR=https://xxxx.mirror.aliyuncs.com bash bootstrap.sh
if [ -n "${DOCKER_MIRROR:-}" ]; then
  echo "==> 配置 Docker 镜像加速：$DOCKER_MIRROR"
  mkdir -p /etc/docker
  [ -f /etc/docker/daemon.json ] && cp /etc/docker/daemon.json "/etc/docker/daemon.json.bak.$(date +%s)"
  cat > /etc/docker/daemon.json <<EOF
{
  "registry-mirrors": ["$DOCKER_MIRROR"]
}
EOF
  systemctl daemon-reload
  systemctl restart docker
  sleep 3
  docker info 2>/dev/null | grep -A2 'Registry Mirrors' || true
fi

echo "==> 4/5 创建目录"
mkdir -p /opt/growth/{backend,frontend,backups,data/files,data/export}
chmod 755 /opt/growth

echo "==> 5/5 完成"
echo "    下一步：上传产物 → 写 .env → docker compose up -d --build"
echo "    磁盘现状："
df -h / | tail -n 1
