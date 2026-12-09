#!/usr/bin/env bash
# Local launcher for the three Jeepay backends. Compatible with macOS Bash 3.2.
set -euo pipefail
umask 077
ROOT=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)
STATE_DIR="$ROOT/.dev/run"
LOG_DIR="$ROOT/.dev/logs"
LOCK_DIR="$STATE_DIR/lock"
SERVICES=(payment manager merchant)
SELECTED=()
JAVA=''
BUILD_FIRST=0
FORCE=0
LOCK_HELD=0
START_TIMEOUT=${DEV_START_TIMEOUT:-90}
STOP_TIMEOUT=${DEV_STOP_TIMEOUT:-30}

usage() {
  cat <<'HELP'
用法：./dev.sh <命令> [all|manager|merchant|payment] [选项]

  start             后台启动，已有进程不会重复启动；缺少 JAR 时自动构建
  stop              优雅关闭（也识别从本项目手动 java -jar 启动的进程）
  status            查看 PID、端口及启动状态；全部运行时退出码为 0，否则为 1
  restart           停止后重新启动
  build             打包三个后端，要求三个服务均已停止
  logs              显示最近 80 行控制台日志（可指定单个服务）
  help              显示帮助

选项：
  --build           start/restart 前打包；仅支持 all，避免覆盖仍在运行的 JAR
  --force           仅 stop/restart 使用：优雅停止超时后才强制结束已核对的进程

示例：
  ./dev.sh start            # 启动全部
  ./dev.sh status           # 停止全部
  ./dev.sh stop             # 查看状态
  ./dev.sh restart --build  # 修改代码后，重新打包并启动
  ./dev.sh restart manager  # 单独重启运营端
  ./dev.sh logs payment     # 查看支付服务日志

环境变量：JAVA_HOME、JAVA_OPTS（以空格分隔的简单 JVM 参数，不执行 shell 语法）
          DEV_START_TIMEOUT（默认 90 秒）、DEV_STOP_TIMEOUT（默认 30 秒）
          DEV_MANAGER_PORT / DEV_MERCHANT_PORT / DEV_PAYMENT_PORT
          DEV_MVN（可执行 Maven 路径，默认使用 mvn 或 ServBay Maven）

默认端口：manager 9217，merchant 9218，payment 9216。
PID 与日志保存到后端根目录的 .dev/，不会启动或停止数据库、Redis、Docker、前端。
已有 JAR 不会自动检测源码更新；修改源码后使用 restart --build。
HELP
}
error() { printf '错误：%s\n' "$*" >&2; }
module() { printf 'jeepay-%s' "$1"; }
jar_path() { printf '%s/jeepay-%s/target/jeepay-%s.jar' "$ROOT" "$1" "$1"; }
pid_path() { printf '%s/jeepay-%s.pid' "$STATE_DIR" "$1"; }
port_for() {
  case "$1" in
    manager) printf '%s' "${DEV_MANAGER_PORT:-9217}" ;;
    merchant) printf '%s' "${DEV_MERCHANT_PORT:-9218}" ;;
    payment) printf '%s' "${DEV_PAYMENT_PORT:-9216}" ;;
  esac
}
positive_integer() { [[ "$1" =~ ^[0-9]+$ ]] && [[ ${#1} -le 5 ]] && (( 10#$1 > 0 && 10#$1 <= 65535 )); }
alive() {
  local state
  kill -0 "$1" 2>/dev/null || return 1
  state=$(ps -p "$1" -o stat= 2>/dev/null) || return 1
  [[ -n "$state" && "$state" != *Z* ]]
}
birth() { ps -p "$1" -o lstart= 2>/dev/null; }
# Never use a process name, a port owner or an unchecked PID file as a kill target.
known_pid() {
  local svc=$1 pid=$2 executable command cwd jar
  alive "$pid" || return 1
  executable=$(ps -p "$pid" -o comm= 2>/dev/null) || return 1
  executable=${executable##*/}
  [[ "$executable" == java ]] || return 1
  command=$(ps -p "$pid" -o command= 2>/dev/null) || return 1
  jar=$(jar_path "$svc")
  case " $command " in
    *" -jar $jar "*) return 0 ;;
    *" -jar jeepay-$svc/target/jeepay-$svc.jar "*|*" -jar ./jeepay-$svc/target/jeepay-$svc.jar "*)
      cwd=$(lsof -a -p "$pid" -d cwd -Fn 2>/dev/null | sed -n 's/^n//p')
      [[ "$cwd" == "$ROOT" ]] && return 0
      ;;
    *" -jar target/jeepay-$svc.jar "*|*" -jar ./target/jeepay-$svc.jar "*)
      cwd=$(lsof -a -p "$pid" -d cwd -Fn 2>/dev/null | sed -n 's/^n//p')
      [[ "$cwd" == "$ROOT/jeepay-$svc" ]] && return 0
      ;;
    *" -jar jeepay-$svc.jar "*|*" -jar ./jeepay-$svc.jar "*)
      cwd=$(lsof -a -p "$pid" -d cwd -Fn 2>/dev/null | sed -n 's/^n//p')
      [[ "$cwd" == "$ROOT/jeepay-$svc/target" ]] && return 0
      ;;
  esac
  return 1
}
find_pids() {
  local svc=$1 pid executable
  while read -r pid executable; do
    [[ "${executable##*/}" == java ]] || continue
    if known_pid "$svc" "$pid"; then printf '%s\n' "$pid"; fi
  done < <(ps -ax -o pid= -o comm=)
}
listening() { lsof -a -p "$2" -nP -iTCP:"$(port_for "$1")" -sTCP:LISTEN -t >/dev/null 2>&1; }
managed_pid() {
  local file saved saved_birth
  file=$(pid_path "$1")
  [[ -f "$file" ]] || return 1
  saved=$(sed -n '1p' "$file"); saved_birth=$(sed -n '2p' "$file")
  [[ "$saved" == "$2" && "$saved_birth" == "$(birth "$2")" ]]
}
status_one() {
  local svc=$1 pids pid count=0 result=0 origin state
  pids=$(find_pids "$svc")
  if [[ -z "$pids" ]]; then
    printf '%-17s 未运行     端口=%s\n' "$(module "$svc")" "$(port_for "$svc")"
    return 1
  fi
  for pid in $pids; do
    count=$((count+1)); origin='手动启动'; state='启动中／未监听'; result=1
    if managed_pid "$svc" "$pid"; then origin='脚本管理'; fi
    if listening "$svc" "$pid"; then state='运行中（端口已监听）'; result=0; fi
    printf '%-17s %s  PID=%s  端口=%s  %s\n' "$(module "$svc")" "$state" "$pid" "$(port_for "$svc")" "$origin"
  done
  if (( count > 1 )); then error "$(module "$svc") 存在多个进程，请检查日志。"; return 1; fi
  return "$result"
}
check_ports() {
  local svc port pids owners
  for svc in "${SELECTED[@]}"; do
    pids=$(find_pids "$svc")
    [[ -z "$pids" ]] || continue
    port=$(port_for "$svc")
    owners=$(lsof -nP -iTCP:"$port" -sTCP:LISTEN -t 2>/dev/null || true)
    if [[ -n "$owners" ]]; then error "端口 $port 已被其他进程占用（PID: ${owners//$'\n'/,}）；不会结束该进程。"; return 1; fi
  done
}
choose_java() {
  local candidate version major output home
  local candidates=()
  if [[ -n "${JAVA_HOME:-}" ]]; then candidates+=("$JAVA_HOME/bin/java"); fi
  candidates+=(/Applications/ServBay/package/openjdk/17/current/bin/java)
  if command -v java >/dev/null 2>&1; then candidates+=("$(command -v java)"); fi
  for candidate in "${candidates[@]}"; do
    [[ -x "$candidate" ]] || continue
    output=$("$candidate" -version 2>&1) || continue
    version=$(printf '%s\n' "$output" | sed -n 's/.*version "\([^"]*\)".*/\1/p' | head -n 1)
    major=${version%%.*}
    [[ "$major" =~ ^[0-9]+$ ]] || continue
    (( major >= 17 )) || continue
    home=$("$candidate" -XshowSettings:properties -version 2>&1 | sed -n 's/^[[:space:]]*java.home = //p' | head -n 1)
    [[ -n "$home" && -x "$home/bin/java" ]] || continue
    JAVA="$home/bin/java"; export JAVA_HOME="$home"; export PATH="$home/bin:$PATH"
    printf 'Java：%s（%s）\n' "$JAVA" "$version"
    return 0
  done
  error '未找到可用的 JDK 17 或更高版本，请设置 JAVA_HOME。'; return 1
}
assert_all_stopped() {
  local svc pids
  for svc in "${SERVICES[@]}"; do
    pids=$(find_pids "$svc")
    if [[ -n "$pids" ]]; then error "$(module "$svc") 仍在运行，不能覆盖 JAR；先执行 ./dev.sh stop 或 ./dev.sh restart --build。"; return 1; fi
  done
}
build_all() {
  local mvn build_log
  assert_all_stopped || return 1
  if [[ -z "$JAVA" ]]; then choose_java || return 1; fi
  mvn=${DEV_MVN:-}
  if [[ -z "$mvn" ]]; then mvn=$(command -v mvn 2>/dev/null || true); fi
  if [[ -z "$mvn" && -x /Applications/ServBay/package/maven/3/current/bin/mvn ]]; then mvn=/Applications/ServBay/package/maven/3/current/bin/mvn; fi
  if [[ -z "$mvn" || ! -x "$mvn" ]]; then error '未找到 Maven，请安装或设置 DEV_MVN。'; return 1; fi
  build_log="$LOG_DIR/build-$(date +%Y%m%d-%H%M%S)-$$.log"
  printf '正在打包三个后端（跳过测试），日志：%s\n' "$build_log"
  if (cd "$ROOT" && "$mvn" -pl jeepay-payment,jeepay-manager,jeepay-merchant -am -DskipTests package >"$build_log" 2>&1); then
    printf '打包完成。\n'
  else error "打包失败，请查看 $build_log"; return 1; fi
}
stop_one() {
  local svc=$1 pids pid original_birth deadline failed=0
  pids=$(find_pids "$svc")
  if [[ -z "$pids" ]]; then rm -f "$(pid_path "$svc")"; printf '%s 已停止。\n' "$(module "$svc")"; return 0; fi
  for pid in $pids; do
    original_birth=$(birth "$pid")
    printf '正在优雅停止 %s（PID=%s）…\n' "$(module "$svc")" "$pid"
    if known_pid "$svc" "$pid" && [[ "$(birth "$pid")" == "$original_birth" ]]; then kill -TERM "$pid" 2>/dev/null || true; fi
    deadline=$((SECONDS+STOP_TIMEOUT))
    while known_pid "$svc" "$pid" && [[ "$(birth "$pid")" == "$original_birth" ]] && (( SECONDS < deadline )); do sleep 1; done
    if known_pid "$svc" "$pid" && [[ "$(birth "$pid")" == "$original_birth" ]]; then
      if (( FORCE )); then
        printf '%s 优雅停止超时，强制结束已核对进程 %s。\n' "$(module "$svc")" "$pid"
        kill -KILL "$pid" 2>/dev/null || true
        deadline=$((SECONDS+5))
        while known_pid "$svc" "$pid" && [[ "$(birth "$pid")" == "$original_birth" ]] && (( SECONDS < deadline )); do sleep 1; done
      else error "$(module "$svc") 停止超时，进程仍保留；查看日志后可使用 stop $svc --force。"; failed=1; fi
    fi
  done
  pids=$(find_pids "$svc")
  if [[ -n "$pids" ]]; then return 1; fi
  rm -f "$(pid_path "$svc")"
  printf '%s 已停止。\n' "$(module "$svc")"
  return "$failed"
}
start_one() {
  local svc=$1 jar port dir run_log pid deadline
  local jvm_args=()
  jar=$(jar_path "$svc"); port=$(port_for "$svc"); dir="$LOG_DIR/$(module "$svc")"
  mkdir -p "$dir" || return 1
  run_log="$dir/console-$(date +%Y%m%d-%H%M%S)-$$.log"
  # Simple whitespace-separated JVM options only: no eval and no shell expansion.
  if [[ -n "${JAVA_OPTS:-}" ]]; then read -r -a jvm_args <<< "$JAVA_OPTS"; fi
  (cd "$ROOT"; exec nohup "$JAVA" ${jvm_args[@]+"${jvm_args[@]}"} -jar "$jar" "--spring.application.name=$(module "$svc")" "--server.port=$port" "--logging.path=$dir") >"$run_log" 2>&1 < /dev/null &
  pid=$!
  if ! printf '%s\n%s\n' "$pid" "$(birth "$pid")" >"$(pid_path "$svc")" || ! ln -sfn "${run_log##*/}" "$dir/console.log"; then
    error "无法保存 $(module "$svc") 的运行记录。"
    stop_one "$svc" || true
    return 1
  fi
  printf '正在启动 %s（PID=%s，端口=%s），日志：%s\n' "$(module "$svc")" "$pid" "$port" "$dir/console.log"
  deadline=$((SECONDS+START_TIMEOUT))
  while alive "$pid" && (( SECONDS < deadline )); do
    if known_pid "$svc" "$pid" && listening "$svc" "$pid" && grep -Eq 'Started .* in [0-9]' "$run_log"; then printf '%s 启动完成。\n' "$(module "$svc")"; return 0; fi
    sleep 1
  done
  error "$(module "$svc") 未能在 ${START_TIMEOUT}s 内完成启动，请查看 ${run_log}（未输出 Started 或进程已退出）。"
  # No automatic SIGKILL; leave an unresponsive JVM visible to status/stop --force.
  stop_one "$svc" || true
  return 1
}
start_selected() {
  local svc missing=0 need_start=0 existing result=0 i
  local started=()
  check_ports || return 1
  for svc in "${SELECTED[@]}"; do
    existing=$(find_pids "$svc")
    if [[ -z "$existing" ]]; then need_start=1; [[ -f "$(jar_path "$svc")" ]] || missing=1; fi
  done
  if (( BUILD_FIRST )); then build_all || return 1
  elif (( missing )); then printf '缺少 JAR，先构建三个后端。\n'; build_all || return 1; fi
  if (( ! need_start )); then printf '所选服务已经运行，不重复启动。\n'; return 0; fi
  if [[ -z "$JAVA" ]]; then choose_java || return 1; fi
  printf '使用当前 target/*.jar；源码有更新时请执行 ./dev.sh restart --build。\n'
  for svc in "${SELECTED[@]}"; do
    existing=$(find_pids "$svc")
    if [[ -n "$existing" ]]; then printf '%s 已在运行，跳过。\n' "$(module "$svc")"; continue; fi
    if [[ ! -f "$(jar_path "$svc")" ]]; then error "缺少 $(jar_path "$svc")"; result=1; break; fi
    if start_one "$svc"; then started+=("$svc"); else result=1; break; fi
  done
  if (( result )); then
    printf '启动未完成，回退本次已新启动的服务；已有进程不受影响。\n'
    for ((i=${#started[@]}-1;i>=0;i--)); do stop_one "${started[$i]}" || true; done
  fi
  return "$result"
}
release_lock() {
  if (( LOCK_HELD )); then rm -f "$LOCK_DIR/owner"; rmdir "$LOCK_DIR" 2>/dev/null || true; fi
}
acquire_lock() {
  mkdir -p "$STATE_DIR" "$LOG_DIR"
  if ! mkdir "$LOCK_DIR" 2>/dev/null; then error "已有 dev.sh 操作或遗留运行锁：${LOCK_DIR}。请先等待其他操作结束；如为异常退出遗留，确认无其他操作后删除该锁目录。"; return 1; fi
  LOCK_HELD=1
  printf '%s\n' "$$" >"$LOCK_DIR/owner"
  trap release_lock EXIT
  trap 'exit 130' INT
  trap 'exit 143' TERM
}

ACTION=${1:-help}
if (( $# )); then shift; fi
TARGET=all
TARGET_SET=0
for arg in "$@"; do
  case "$arg" in
    --build) BUILD_FIRST=1 ;;
    --force) FORCE=1 ;;
    all|manager|merchant|payment)
      if (( TARGET_SET )); then error '只能选择一个服务或 all。'; exit 2; fi
      TARGET="$arg"; TARGET_SET=1 ;;
    *) error "未知参数：$arg"; usage >&2; exit 2 ;;
  esac
done
case "$ACTION" in help|-h|--help) usage; exit 0 ;; start|stop|status|restart|build|logs) ;; *) error "未知命令：$ACTION"; usage >&2; exit 2 ;; esac
if (( BUILD_FIRST )) && [[ "$ACTION" != start && "$ACTION" != restart || "$TARGET" != all ]]; then error '--build 仅支持 start/restart all。'; exit 2; fi
if (( FORCE )) && [[ "$ACTION" != stop && "$ACTION" != restart ]]; then error '--force 仅支持 stop/restart。'; exit 2; fi
if [[ "$ACTION" == build && "$TARGET" != all ]]; then error 'build 始终构建三个后端，请勿指定单个服务。'; exit 2; fi
for tool in ps lsof; do if ! command -v "$tool" >/dev/null 2>&1; then error "缺少命令 $tool。"; exit 1; fi; done
if ! positive_integer "$START_TIMEOUT" || ! positive_integer "$STOP_TIMEOUT"; then error '超时须为 1–65535 的整数秒。'; exit 2; fi
for svc in "${SERVICES[@]}"; do if ! positive_integer "$(port_for "$svc")"; then error "$svc 端口无效。"; exit 2; fi; done
if [[ "$(port_for manager)" == "$(port_for merchant)" || "$(port_for manager)" == "$(port_for payment)" || "$(port_for merchant)" == "$(port_for payment)" ]]; then error '三个后端必须使用不同端口。'; exit 2; fi
START_TIMEOUT=$((10#$START_TIMEOUT)); STOP_TIMEOUT=$((10#$STOP_TIMEOUT))
if [[ "$TARGET" == all ]]; then SELECTED=("${SERVICES[@]}"); else SELECTED=("$TARGET"); fi
case "$ACTION" in
  help) usage ;;
  status)
    result=0
    for svc in "${SELECTED[@]}"; do status_one "$svc" || result=1; done
    exit "$result"
    ;;
  logs)
    files=()
    for svc in "${SELECTED[@]}"; do file="$LOG_DIR/$(module "$svc")/console.log"; if [[ -f "$file" ]]; then files+=("$file"); else printf '%s 尚无脚本启动日志。\n' "$(module "$svc")"; fi; done
    if (( ${#files[@]} )); then tail -n 80 "${files[@]}"; fi
    ;;
  *)
    acquire_lock
    if [[ "$ACTION" == stop || "$ACTION" == restart ]]; then
      result=0
      for ((i=${#SELECTED[@]}-1;i>=0;i--)); do stop_one "${SELECTED[$i]}" || result=1; done
      if (( result )); then exit 1; fi
    fi
    case "$ACTION" in start|restart) start_selected ;; build) build_all ;; esac
    ;;
esac
