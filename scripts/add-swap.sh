#!/usr/bin/env bash
# 给小内存服务器加 swap（默认 6G），解决本机构建前端时内存不足。需 root：sudo ./scripts/add-swap.sh [GB]
set -euo pipefail
GB="${1:-6}"
[ -f /swapfile ] && { echo "/swapfile 已存在："; swapon --show; exit 0; }
fallocate -l "${GB}G" /swapfile 2>/dev/null || dd if=/dev/zero of=/swapfile bs=1M count=$((GB*1024))
chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
sysctl -w vm.swappiness=20 >/dev/null
free -h
