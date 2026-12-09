#!/usr/bin/env bash
# Isolated lifecycle tests. Never start a real Jeepay JAR or contact a database/channel.
set -euo pipefail
SCRIPT=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd -P)/dev.sh
JDK=${JAVA_HOME:-/Applications/ServBay/package/openjdk/17/current}
if [[ ! -x "$JDK/bin/javac" ]]; then JDK=/Applications/ServBay/package/openjdk/17/current; fi
if [[ ! -x "$JDK/bin/javac" ]]; then printf '需要 JDK 17。\n' >&2; exit 1; fi
export JAVA_HOME="$JDK"
BASE=$(mktemp -d /tmp/jeepay-dev-tests.XXXXXX)
ROOT="$BASE/project with spaces"
mkdir -p "$ROOT"
cp "$SCRIPT" "$ROOT/dev.sh"
chmod +x "$ROOT/dev.sh"
export DEV_START_TIMEOUT=8 DEV_STOP_TIMEOUT=3
UNRELATED=''
MANUAL=''
cleanup() {
  "$ROOT/dev.sh" stop --force >/dev/null 2>&1 || true
  for pid in "$UNRELATED" "$MANUAL"; do if [[ -n "$pid" ]]; then kill -TERM "$pid" 2>/dev/null || true; fi; done
  if [[ "${DEV_TEST_KEEP:-0}" == 1 ]]; then printf 'TEST_DIR=%s\n' "$BASE"; else rm -rf "$BASE"; fi
}
trap cleanup EXIT
fail() { printf 'FAIL: %s\n' "$*" >&2; exit 1; }
assert_dead() {
  local state
  state=$(ps -p "$1" -o stat= 2>/dev/null || true)
  [[ -z "$state" || "$state" == *Z* ]] || fail "进程未退出：$1"
}
cat > "$BASE/DevFixture.java" <<'JAVA'
import java.net.*;
public class DevFixture {
  public static void main(String[] args) throws Exception {
    if(args.length>0&&args[0].equals("--ports")) {
      try(var a=new ServerSocket(0);var b=new ServerSocket(0);var c=new ServerSocket(0);var d=new ServerSocket(0)) { System.out.printf("%d %d %d %d%n",a.getLocalPort(),b.getLocalPort(),c.getLocalPort(),d.getLocalPort()); }return;
    }
    String service="";int port=0;
    for(String arg:args){if(arg.startsWith("--server.port="))port=Integer.parseInt(arg.substring(14));if(arg.startsWith("--spring.application.name="))service=arg.substring(26);}
    if(service.equals(System.getenv("FIXTURE_FAIL_SERVICE")))System.exit(4);
    ServerSocket socket=new ServerSocket(port);
    Runtime.getRuntime().addShutdownHook(new Thread(()->{try{if("1".equals(System.getenv("FIXTURE_SLOW_STOP")))Thread.sleep(15000);socket.close();}catch(Exception ignored){}}));
    System.out.println("Started DevFixtureApplication in 0.1 seconds");
    while(!socket.isClosed()){try{socket.accept().close();}catch(java.io.IOException ignored){}}
  }
}
JAVA
"$JDK/bin/javac" -d "$BASE" "$BASE/DevFixture.java"
"$JDK/bin/jar" --create --file "$BASE/fixture.jar" --main-class DevFixture -C "$BASE" DevFixture.class
read -r DEV_PAYMENT_PORT DEV_MANAGER_PORT DEV_MERCHANT_PORT OTHER_PORT < <("$JDK/bin/java" -cp "$BASE" DevFixture --ports)
export DEV_PAYMENT_PORT DEV_MANAGER_PORT DEV_MERCHANT_PORT
for svc in payment manager merchant; do mkdir -p "$ROOT/jeepay-$svc/target"; cp "$BASE/fixture.jar" "$ROOT/jeepay-$svc/target/jeepay-$svc.jar"; done
cp "$BASE/fixture.jar" "$ROOT/unrelated.jar"
wait_port() { local deadline=$((SECONDS+8)); while ! lsof -a -p "$1" -iTCP:"$2" -sTCP:LISTEN -t >/dev/null 2>&1; do if (( SECONDS>=deadline )); then fail '测试 JVM 未监听'; fi; sleep 1; done; }

/bin/bash -n "$ROOT/dev.sh"
(cd /; "$ROOT/dev.sh" help) > "$BASE/help.out"
if "$ROOT/dev.sh" status > "$BASE/status.out"; then fail '未启动时状态应非 0'; fi
if "$ROOT/dev.sh" start manager --build > "$BASE/invalid-args.out" 2>&1; then fail '非法构建参数未拒绝'; fi
if DEV_MANAGER_PORT=invalid "$ROOT/dev.sh" status > "$BASE/invalid-port.out" 2>&1; then fail '非法端口未拒绝'; fi
mkdir -p "$ROOT/.dev/run/lock"
if "$ROOT/dev.sh" start > "$BASE/lock.out" 2>&1; then fail '重复操作锁未生效'; fi
rmdir "$ROOT/.dev/run/lock"
JAVA_OPTS="-Xms16m -Xmx48m" "$ROOT/dev.sh" start > "$BASE/start.out" 2>&1 || { cat "$BASE/start.out"; fail '启动失败'; }
"$ROOT/dev.sh" status > "$BASE/status.out" || fail '启动后状态错误'
BEFORE=$(cat "$ROOT/.dev/run/jeepay-manager.pid")
"$ROOT/dev.sh" start > "$BASE/repeated.out" 2>&1
[[ "$BEFORE" == "$(cat "$ROOT/.dev/run/jeepay-manager.pid")" ]] || fail '重复启动改变 PID'
if "$ROOT/dev.sh" build > "$BASE/build-guard.out" 2>&1; then fail '运行中不能打包覆盖 JAR'; fi
"$JDK/bin/java" -jar "$ROOT/unrelated.jar" "--server.port=$OTHER_PORT" --spring.application.name=jeepay-manager > "$BASE/unrelated.log" 2>&1 &
UNRELATED=$!;wait_port "$UNRELATED" "$OTHER_PORT"
"$ROOT/dev.sh" stop > "$BASE/stop.out" 2>&1
kill -0 "$UNRELATED" || fail '误杀其他 JAR'
if "$ROOT/dev.sh" status > "$BASE/stopped.out"; then fail '停止后仍运行'; fi
printf '%s\nforged\n' "$UNRELATED" > "$ROOT/.dev/run/jeepay-manager.pid"
"$ROOT/dev.sh" stop manager > "$BASE/forged.out" 2>&1
kill -0 "$UNRELATED" || fail '信任了伪造 PID 文件'
printf 'PASS start/status/stop/idempotence/build-guard/foreign-PID\n'

(cd "$ROOT"; exec "$JDK/bin/java" -jar jeepay-manager/target/jeepay-manager.jar "--server.port=$DEV_MANAGER_PORT" --spring.application.name=jeepay-manager) > "$BASE/manual.log" 2>&1 &
MANUAL=$!;wait_port "$MANUAL" "$DEV_MANAGER_PORT"
"$ROOT/dev.sh" status manager > "$BASE/manual-status.out" || fail '未识别相对路径手动启动'
"$ROOT/dev.sh" stop manager > "$BASE/manual-stop.out" 2>&1
assert_dead "$MANUAL";MANUAL=''
(cd "$ROOT/jeepay-manager"; exec "$JDK/bin/java" -jar target/jeepay-manager.jar "--server.port=$DEV_MANAGER_PORT") > "$BASE/module-manual.log" 2>&1 &
MANUAL=$!;wait_port "$MANUAL" "$DEV_MANAGER_PORT"
"$ROOT/dev.sh" stop manager > "$BASE/module-manual-stop.out" 2>&1
assert_dead "$MANUAL";MANUAL=''
"$JDK/bin/java" -jar "$ROOT/unrelated.jar" "--server.port=$DEV_MANAGER_PORT" > "$BASE/conflict.log" 2>&1 &
MANUAL=$!;wait_port "$MANUAL" "$DEV_MANAGER_PORT"
if "$ROOT/dev.sh" start manager > "$BASE/conflict.out" 2>&1; then fail '端口冲突未阻止启动'; fi
kill -0 "$MANUAL" || fail '误杀端口占用者'
kill -TERM "$MANUAL";wait "$MANUAL" 2>/dev/null || true;MANUAL=''
printf 'PASS manual-relative-JAR/port-conflict\n'

if FIXTURE_FAIL_SERVICE=jeepay-merchant "$ROOT/dev.sh" start > "$BASE/failure.out" 2>&1; then cat "$BASE/failure.out"; fail '未发现 JVM 启动失败'; fi
if "$ROOT/dev.sh" status > "$BASE/rollback.out"; then fail '失败后没有回退本次启动'; fi
for svc in payment manager merchant; do [[ ! -f "$ROOT/.dev/run/jeepay-$svc.pid" ]] || fail '启动失败遗留 PID 文件'; done
printf 'PASS failed-start-rollback\n'

FIXTURE_SLOW_STOP=1 "$ROOT/dev.sh" start manager > "$BASE/slow-start.out" 2>&1
if DEV_STOP_TIMEOUT=1 "$ROOT/dev.sh" stop manager > "$BASE/slow-stop.out" 2>&1; then fail '超时不能虚报已停止'; fi
"$ROOT/dev.sh" status manager > "$BASE/slow-status.out" || fail '优雅停止超时不应隐式强杀'
DEV_STOP_TIMEOUT=1 "$ROOT/dev.sh" stop manager --force > "$BASE/force.out" 2>&1
if "$ROOT/dev.sh" status manager > "$BASE/force-status.out"; then fail '强制停止失败'; fi
printf 'PASS graceful-timeout/explicit-force\n'

export FIXTURE_ROOT="$ROOT" FIXTURE_TEMPLATE="$BASE/fixture.jar" FIXTURE_BUILD_MARKER="$BASE/build.called"
cat > "$BASE/mvn" <<'MVN'
#!/usr/bin/env bash
set -e
printf 'build\n' >> "$FIXTURE_BUILD_MARKER"
for svc in payment manager merchant; do cp "$FIXTURE_TEMPLATE" "$FIXTURE_ROOT/jeepay-$svc/target/jeepay-$svc.jar"; done
MVN
chmod +x "$BASE/mvn";export DEV_MVN="$BASE/mvn"
rm "$ROOT/jeepay-payment/target/jeepay-payment.jar"
"$ROOT/dev.sh" start payment > "$BASE/auto-build.out" 2>&1
[[ $(wc -l < "$FIXTURE_BUILD_MARKER") -eq 1 ]] || fail '缺 JAR 未自动构建'
"$ROOT/dev.sh" restart --build > "$BASE/restart-build.out" 2>&1
[[ $(wc -l < "$FIXTURE_BUILD_MARKER") -eq 2 ]] || fail 'restart --build 未打包'
"$ROOT/dev.sh" status > "$BASE/rebuilt-status.out" || fail '重新构建后未启动三个服务'
"$ROOT/dev.sh" logs payment > "$BASE/logs.out"
grep -q 'Started DevFixtureApplication' "$BASE/logs.out" || fail '日志入口错误'
"$ROOT/dev.sh" stop > "$BASE/final-stop.out" 2>&1
kill -0 "$UNRELATED" || fail '其他 Java 服务被影响'
printf 'PASS missing-JAR-auto-build/restart-build/logs\n'
printf 'ALL DEV SCRIPT TESTS PASSED\n'
