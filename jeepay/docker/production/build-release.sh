#!/usr/bin/env bash
# 本机／CI 发布：隔离源码副本、生产构建、前端构建、镜像组装。只有 push 子命令上传 ACR。
set -euo pipefail
SOURCE_ROOT=$(cd "$(dirname "$0")/../../.." && pwd)
ACTION=${1:-help}
case "$ACTION" in
  prepare|backend|frontend|images|push|all) ;;
  *) cat <<'HELP'
用法：bash jeepay/docker/production/build-release.sh prepare|backend|frontend|images|push|all
环境：JEEPAY_RELEASE=release-20261212-01
      JEEPAY_BUILD_DIR=/绝对路径/新的构建目录（默认 ~/Documents/build/java-jeepay-$JEEPAY_RELEASE）
      JEEPAY_REGISTRY=ACR域名/命名空间（images/push/all 必填）
      JEEPAY_PAY_API=https://公网支付域名（frontend/all 必填）
可选：JEEPAY_BASE_IMAGE=eclipse-temurin:17-jre-alpine，JEEPAY_PLATFORM=linux/amd64
      JEEPAY_NODE_BIN=/Node版本的bin目录（仅影响前端构建）
all=prepare + backend + frontend + images，不推送、不部署、不连接生产数据库。
HELP
     [[ "$ACTION" == help ]] && exit 0 || exit 1 ;;
esac
: "${JEEPAY_RELEASE:?请设置本次新发布标签}"
[[ "$JEEPAY_RELEASE" =~ ^[A-Za-z0-9_][A-Za-z0-9_.-]*$ ]] || { echo '发布标签格式错误' >&2; exit 1; }
BUILD_DIR=${JEEPAY_BUILD_DIR:-"$HOME/Documents/build/java-jeepay-$JEEPAY_RELEASE"}
[[ "$BUILD_DIR" == /* && "$BUILD_DIR" != / ]] || { echo '构建目录必须是独立绝对路径' >&2; exit 1; }
# 解析符号链接，禁止将构建目录放入源码树内造成递归复制或删除开发产物。
BUILD_DIR=$(python3 -c 'import os,sys; print(os.path.realpath(sys.argv[1]))' "$BUILD_DIR")
case "$BUILD_DIR/" in "$SOURCE_ROOT/"*) echo '构建目录不能位于源码目录内' >&2; exit 1;; esac
ROOT="$BUILD_DIR/jeepay"
prepare() {
  [[ ! -e "$BUILD_DIR" ]] || { echo "构建目录已存在，请使用新的目录：$BUILD_DIR" >&2; exit 1; }
  mkdir -p "$BUILD_DIR"
  rsync -a --exclude='.git' --exclude='target' --exclude='node_modules' --exclude='dist' \
    --exclude='logs' --exclude='uploads' --exclude='.dev' --exclude='.env' --exclude='.env.local' \
    --exclude='jeepay/docker/production/production.env' --exclude='jeepay/docker/production/redis.conf' \
    --exclude='*.pem' --exclude='*.key' "$SOURCE_ROOT/" "$BUILD_DIR/"
  # 每个后续阶段都必须使用本次隔离副本，不在源代码运行目录 clean。
  printf '%s\n' "$JEEPAY_RELEASE" > "$BUILD_DIR/.jeepay-release"
  echo "构建副本已创建：$BUILD_DIR"
}
require_snapshot() {
  [[ -f "$BUILD_DIR/.jeepay-release" && "$(cat "$BUILD_DIR/.jeepay-release")" == "$JEEPAY_RELEASE" ]] || {
    echo '请先执行 prepare，并使用相同发布标签和构建目录' >&2; exit 1;
  }
}
backend() {
  require_snapshot
  if [[ ! -x "${JAVA_HOME:-}/bin/java" && -x /Applications/ServBay/package/openjdk/17/current/bin/java ]]; then
    export JAVA_HOME=/Applications/ServBay/package/openjdk/17/current
  fi
  [[ -z "${JAVA_HOME:-}" ]] || export PATH="$JAVA_HOME/bin:$PATH"
  (cd "$ROOT" && mvn -B -Pproduction -pl jeepay-payment,jeepay-manager,jeepay-merchant -am clean verify)
  python3 "$ROOT/docker/production/check-artifacts.py" "$ROOT"
  python3 "$ROOT/docker/production/validate.py"
}
frontend() {
  require_snapshot
  : "${JEEPAY_PAY_API:?请设置收银台公网支付API地址}"
  [[ "$JEEPAY_PAY_API" == https://* && "$JEEPAY_PAY_API" != */ ]] || { echo 'API需为HTTPS地址且无尾部斜杠' >&2; exit 1; }
  if [[ -n "${JEEPAY_NODE_BIN:-}" ]]; then export PATH="$JEEPAY_NODE_BIN:$PATH"; fi
  for role in manager merchant cashier; do
    local api=''
    [[ "$role" != cashier ]] || api="$JEEPAY_PAY_API"
    (cd "$BUILD_DIR/jeepay-ui/jeepay-ui-$role" && npm ci && env VITE_API_BASE_URL="$api" VITE_BASE_URL=/ npm run build)
  done
}
registry_check() {
  : "${JEEPAY_REGISTRY:?请设置ACR域名/命名空间}"
  [[ "$JEEPAY_REGISTRY" != *://* && "$JEEPAY_REGISTRY" == */* && "$JEEPAY_REGISTRY" != */ ]] || { echo '镜像仓库地址格式错误' >&2; exit 1; }
}
images() {
  require_snapshot; registry_check
  python3 "$ROOT/docker/production/check-artifacts.py" "$ROOT"
  for role in payment manager merchant; do
    docker build --platform "${JEEPAY_PLATFORM:-linux/amd64}" --provenance=false --sbom=false \
      --build-arg "BASE_IMAGE=${JEEPAY_BASE_IMAGE:-eclipse-temurin:17-jre-alpine}" \
      -t "$JEEPAY_REGISTRY/$role:$JEEPAY_RELEASE" "$ROOT/jeepay-$role"
  done
}
push() {
  require_snapshot; registry_check
  for role in payment manager merchant; do
    docker push --platform "${JEEPAY_PLATFORM:-linux/amd64}" "$JEEPAY_REGISTRY/$role:$JEEPAY_RELEASE"
  done
}
if [[ "$ACTION" == all ]]; then
  registry_check
  : "${JEEPAY_PAY_API:?请设置收银台公网支付API地址}"
  prepare; backend; frontend; images
else
  "$ACTION"
fi
