#!/usr/bin/env bash
# 构建 fast 模组。
#
# 这台机器上踩过的坑（别改回去）：
#   1. JAVA_HOME 为空时 gradle.bat 退回 PATH 里的 jre1.8，Gradle 8.8 daemon 起不来；
#   2. JDK / Gradle 放在含全角括号的目录（C:\Users\ZhuanZ（无密码））会让 worker 的 -cp
#      解码失败（ClassNotFoundException: SystemApplicationClassLoaderWorker）；
#   3. --no-daemon 会 fork 一个 single-use daemon，在这里经常"daemon has disappeared"直接死掉，
#      所以**禁止用 --no-daemon**；
#   4. 每次构建都杀 daemon 会强制冷启动，而冷启动正是最容易卡住的一步。所以现在默认复用
#      已有 daemon，构建没出结果才杀干净重来一次；
#   5. 输出接 grep/head 管道时 GBK + 缓冲看起来像卡死，一律重定向到日志文件。
#
# 2026-11-28 实测：复用 daemon 这条路在这台机器上已经不可靠 —— 连续三次普通构建全部卡在
# "Starting a Gradle Daemon"（日志只有 110 字节），两次 --kill 冷启动反而都是 25~30 秒成功。
# 所以默认行为改成「先杀干净再构建」，要复用得显式加 --reuse。
#
# 用法：bash tools/build.sh          正常构建（默认杀 daemon + 清 registry，冷启动）
#       bash tools/build.sh --reuse  复用已有 daemon（只清锁，不杀 daemon）

set -u

ROOT="D:/Minecraft/fast_mod/fast-forge-1.20.1-47.4.0"
cd "$ROOT" || exit 1
mkdir -p build/tmp

KILL=1
ARGS=()
for arg in "$@"; do
    if [ "$arg" = "--kill" ]; then
        KILL=1
    elif [ "$arg" = "--reuse" ]; then
        KILL=0
    else
        ARGS+=("$arg")
    fi
done

export GRADLE_USER_HOME="$ROOT/.gradle/sandbox-gh"
export JAVA_HOME="D:/Minecraft/jdk21"
export PATH="$JAVA_HOME/bin:$PATH"
GB="D:/Minecraft/gradle-8.8/bin/gradle.bat"
LOG=build/tmp/build.log

if [ ! -f "$GB" ]; then
    echo "找不到 $GB" >&2
    exit 2
fi
if [ ! -x "$JAVA_HOME/bin/java.exe" ]; then
    echo "找不到 JDK：$JAVA_HOME/bin/java.exe" >&2
    exit 2
fi

# 只杀 gradle 自己的 java，绝不碰 Minecraft 游戏进程
java_pids() {
    powershell.exe -NoProfile -Command \
        "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -match 'GradleDaemon|gradle-launcher|gradle-8\.8' } | ForEach-Object { \$_.ProcessId }" \
        2>/dev/null | tr -d '\r' | grep -E '^[0-9]+$'
}

kill_daemon() {
    local pids
    pids=$(java_pids)
    [ -z "$pids" ] && return 0
    echo "$pids" | while read -r pid; do
        powershell.exe -NoProfile -Command "Stop-Process -Id $pid -Force -ErrorAction SilentlyContinue" >/dev/null 2>&1
    done
}

wait_gone() {
    local i=0
    while [ $i -lt 12 ]; do
        [ -z "$(java_pids)" ] && return 0
        sleep 1
        i=$((i + 1))
    done
    return 1
}

clean_locks() {
    rm -rf .gradle/vcs-1
    rm -f .gradle/file-access.bin .gradle/file-access*.bin .gradle/journal-1.lock
    rm -f .gradle/executionHistory/executionHistory.lock
    rm -f .gradle/buildOutputCleanup/buildOutputCleanup.lock
    # 构建被中断（Ctrl+C / 工具 kill）时，这两块会被写坏，下次启动直接卡在
    # "Starting a Gradle Daemon" 不动。删掉重来只多花十几秒，比卡十分钟强。
    rm -rf .gradle/8.8 .gradle/daemon-reg .gradle/daemon-reg-test
    rm -rf .gradle/sandbox-gh/daemon
    # 注意：**不要删** .gradle/sandbox-gh/caches/8.8。
    # 里面有 ForgeGradle 的 artifact transform 缓存（deobf 产物），删掉之后每次构建都要
    # 重新 deobf 所有 mod jar，而这一步需要原始 artifact；离线构建会直接失败，
    # 联网构建又会长时间卡在依赖解析（表现为「卡构建」）。
    rm -f .gradle/sandbox-gh/caches/*/*.lock .gradle/sandbox-gh/caches/*/*/*.lock
}

build_once() {
    local limit="$1"
    timeout "$limit" "$GB" build --offline --console=plain --daemon --no-watch-fs \
        "${ARGS[@]}" > "$LOG" 2>&1
}

finished() {
    grep -qE "BUILD (SUCCESSFUL|FAILED)" "$LOG" 2>/dev/null
}

report() {
    python - "$LOG" <<'PY'
import io, sys
s = io.open(sys.argv[1], "rb").read().decode("gbk", errors="replace")
lines = s.splitlines()
errs = []
for i, line in enumerate(lines):
    if "错误" in line or "FAILED" in line:
        errs.extend(lines[max(0, i - 1):i + 6])
        errs.append("-" * 40)
print("\n".join(errs[-60:]) if errs else "（无编译错误）")
tail = [l for l in lines if "BUILD" in l]
print("\n".join(tail[-2:]) if tail else "（日志里没有 BUILD 结果行）")
PY
}

if [ "$KILL" = "1" ]; then
    echo "[1/3] 清 daemon + registry + 锁（默认行为）"
    kill_daemon
    wait_gone || true
    rm -rf "$GRADLE_USER_HOME/daemon"
    clean_locks
else
    echo "[1/3] --reuse：复用已有 daemon，只清锁"
    clean_locks
fi

echo "[2/3] 构建（超时 300 秒）  JAVA_HOME=$JAVA_HOME"
build_once 300
CODE=$?

if ! finished; then
    echo "  [!] 这次没拿到构建结果（exit=$CODE），杀 daemon + 清 registry 后重来一次"
    kill_daemon
    wait_gone || true
    rm -rf "$GRADLE_USER_HOME/daemon" "$GRADLE_USER_HOME/caches/8.8/kotlin-dsl" "$GRADLE_USER_HOME/.tmp"
    clean_locks
    build_once 300
    CODE=$?
fi

echo "[3/3] 结果（exit=$CODE）"
report
exit $CODE
