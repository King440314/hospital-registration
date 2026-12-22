#!/usr/bin/env bash
# ============================================================
# 压测基线单档采集脚本（12/22 基线 / 12/24 优化后复测复用）
#
# 前置：
#   - 应用已用 JDK 17 启动（建议 --hospital.sentinel.enabled=false --hospital.reconcile.enabled=false），
#     并从仓库根目录带 GC 日志启动：
#     -Xlog:gc*:file=logs/gc-baseline.log:time,uptime,level,tags:filecount=5,filesize=20m
#   - MySQL / Redis(Docker) / JMeter 可用；MySQL 慢日志已开（log_output=TABLE，long_query_time<=0.1）
# 用法：
#   bash jmeter/scripts/run-baseline-tier.sh <tier> <threads> <loops> <rampUp>
#   例：bash jmeter/scripts/run-baseline-tier.sh L3 1000 1 10
#   热身：bash jmeter/scripts/run-baseline-tier.sh warmup 50 1 5
#
# 产物（均已 gitignore，不入库）：
#   jmeter/result/baseline/<tier>.jtl + html-<tier>/
#   logs/baseline/<tier>/{jmeter.log,jstat.txt,metrics-samples.txt,actuator-before/after.txt,
#                         sql-diag.txt,db-check.txt,redis-*.txt,jfr-<tier>.jfr}
# 环境变量可覆盖：DB_USER/DB_PASSWORD/REDIS_CONTAINER/JMETER_HOME/JAVA_BIN/JAVA_HOME/HEAP/HOST
# ============================================================
set -euo pipefail

if [ "$#" -ne 4 ]; then
    echo "Usage: $0 <tier> <threads> <loops> <rampUp>" >&2
    echo "  e.g. $0 L3 1000 1 10" >&2
    exit 1
fi

TIER="$1"
THREADS="$2"
LOOPS="$3"
RAMP="$4"

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$REPO_ROOT"

HOST="${HOST:-http://localhost:8080}"
DB_USER="${DB_USER:-root}"
DB_PASSWORD="${DB_PASSWORD:-13563246810}"
REDIS_CONTAINER="${REDIS_CONTAINER:-hospital-redis}"
JMETER_HOME="${JMETER_HOME:-/d/javaProject/.tools/apache-jmeter-5.6.3}"
JMETER_BIN="$JMETER_HOME/bin/jmeter.sh"
JAVA_BIN="${JAVA_BIN:-/c/Users/huang/.jdks/openjdk-17.0.2/bin}"
# JMeter 5.6.3 的 Groovy 断言不支持 Java 24 的 class 版本；这里强制用 JDK 17（可用 JAVA17_HOME 覆盖）
export JAVA_HOME="${JAVA17_HOME:-C:/Users/huang/.jdks/openjdk-17.0.2}"
export PATH="$JAVA_BIN:$PATH"
export HEAP="${HEAP:--Xms2g -Xmx2g -XX:MaxMetaspaceSize=512m}"
if ! "$JAVA_BIN/java" -version 2>&1 | grep -q 'version "17'; then
    echo "JDK 17 is required for JMeter (set JAVA17_HOME / JAVA_BIN)" >&2
    exit 1
fi

MYSQL=(mysql -u"$DB_USER" "-p$DB_PASSWORD" --default-character-set=utf8mb4)
JTL_DIR="$REPO_ROOT/jmeter/result/baseline"
OUT_DIR="$REPO_ROOT/logs/baseline/$TIER"
JTL="$JTL_DIR/$TIER.jtl"
HTML_DIR="$JTL_DIR/html-$TIER"

mkdir -p "$OUT_DIR" "$JTL_DIR"
rm -f "$JTL"
rm -rf "$HTML_DIR"

# PROFILE=0：干净基线（不启 JFR / 不额外轮询 actuator，仅保留 Prometheus 既有 5s 抓取与轻量 jstat）；
# PROFILE=1：瓶颈诊断（额外采集 JFR + 1s actuator 指标样本，会带来一定采样开销）。
PROFILE="${PROFILE:-1}"

log() { echo "[$(date +%H:%M:%S)] $*"; }

{
    echo "tier=$TIER threads=$THREADS loops=$LOOPS rampUp=$RAMP profile=$PROFILE"
    echo "started_at=$(date -Iseconds)"
} > "$OUT_DIR/meta.txt"
redis() { docker exec "$REDIS_CONTAINER" redis-cli "$@"; }

log "tier=$TIER threads=$THREADS loops=$LOOPS rampUp=$RAMP"

# ---------- 1. 复位压测数据并预热 ----------
log "reset load-test data (cleanup -> redis del -> seed -> preheat)"
"${MYSQL[@]}" < db/cleanup_jmeter_data.sql >/dev/null 2>&1
for sid in $(seq 9001 9010); do
    redis DEL "stock:schedule:$sid" "stock:init:$sid" "user:hold:$sid" "queue:$sid" "waitlist:$sid" >/dev/null
done
"${MYSQL[@]}" < db/seed_jmeter_users.sql >/dev/null 2>&1

ADMIN_TOKEN=$(curl -s -X POST "$HOST/api/v1/auth/login" \
    -H 'Content-Type: application/json' \
    -d '{"phone":"13900139000","password":"e10adc3949ba59abbe56e057f20f883e"}' \
    | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
if [ -z "$ADMIN_TOKEN" ]; then
    echo "admin login failed, is the app up at $HOST ?" >&2
    exit 1
fi
for sid in $(seq 9001 9010); do
    curl -s -X POST "$HOST/api/v1/admin/schedules/$sid/open" \
        -H "Authorization: Bearer $ADMIN_TOKEN" >/dev/null
done

# ---------- 2. 清空本轮诊断数据 ----------
"${MYSQL[@]}" -e "TRUNCATE TABLE mysql.slow_log;" >/dev/null 2>&1 || true
"${MYSQL[@]}" -e "TRUNCATE TABLE performance_schema.events_statements_summary_by_digest;" >/dev/null 2>&1 || true
redis CONFIG SET slowlog-log-slower-than 10000 >/dev/null 2>&1 || true
redis SLOWLOG RESET >/dev/null 2>&1 || true

# ---------- 3. 采样器：actuator 指标 / jstat / JFR ----------
PID=$(jps -l | awk '/hospital-registration\.jar|com\.hospital\.HospitalApplication/{print $1; exit}')
if [ -z "$PID" ]; then
    echo "app JVM not found via jps; please start the app first" >&2
    exit 1
fi
log "app pid=$PID"
curl -s "$HOST/actuator/prometheus" > "$OUT_DIR/actuator-before.txt" 2>/dev/null || true

jstat -gcutil "$PID" 500 300 > "$OUT_DIR/jstat.txt" 2>&1 &
JSTAT_PID=$!

JFR_FILE=""
SAMPLER_PID=""
if [ "$PROFILE" = "1" ]; then
    JFR_FILE=$(cygpath -m "$OUT_DIR/jfr-$TIER.jfr" 2>/dev/null || echo "$OUT_DIR/jfr-$TIER.jfr")
    jcmd "$PID" JFR.start name="baseline-$TIER" filename="$JFR_FILE" settings=profile duration=120s \
        > "$OUT_DIR/jfr-start.txt" 2>&1 || true

    (
        while true; do
            echo "===== $(date +%s) ====="
            curl -s -m 2 "$HOST/actuator/prometheus" 2>/dev/null \
                | grep -E '^(process_cpu_usage|system_cpu_usage|hikaricp_connections_(active|pending|timeout_total)|jvm_memory_used_bytes\{.*area="heap"|jvm_gc_pause_seconds_(count|sum)|jvm_threads_live_threads)' \
                || true
            sleep 1
        done
    ) > "$OUT_DIR/metrics-samples.txt" 2>&1 &
    SAMPLER_PID=$!
fi

# ---------- 4. 运行 JMeter ----------
log "run JMeter -> $JTL"
set +e
"$JMETER_BIN" -n -t jmeter/hospital-load-test.jmx \
    -l "$JTL" -e -o "$HTML_DIR" \
    -Jthreads="$THREADS" -JrampUp="$RAMP" -Jloops="$LOOPS" \
    -JuserFile="$REPO_ROOT/jmeter/data/users.csv" > "$OUT_DIR/jmeter.log" 2>&1
JMETER_EXIT=$?
set -e

# ---------- 5. 收尾采样与采集 ----------
curl -s "$HOST/actuator/prometheus" > "$OUT_DIR/actuator-after.txt" 2>/dev/null || true
if [ -n "$SAMPLER_PID" ]; then
    kill "$SAMPLER_PID" 2>/dev/null || true
    wait "$SAMPLER_PID" 2>/dev/null || true
fi
kill "$JSTAT_PID" 2>/dev/null || true
wait "$JSTAT_PID" 2>/dev/null || true
if [ -n "$JFR_FILE" ]; then
    jcmd "$PID" JFR.stop name="baseline-$TIER" filename="$JFR_FILE" > "$OUT_DIR/jfr-stop.txt" 2>&1 || true
fi

"${MYSQL[@]}" < db/diag_slow_query.sql > "$OUT_DIR/sql-diag.txt" 2>&1 || true
"${MYSQL[@]}" -e "
USE hospital;
SELECT COUNT(*) AS total, SUM(status = 'PAID') AS paid, COUNT(DISTINCT schedule_id) AS schedules
FROM registration WHERE schedule_id BETWEEN 9001 AND 9010;
SELECT schedule_id, COUNT(*) AS orders, MIN(queue_no) AS min_q, MAX(queue_no) AS max_q
FROM registration WHERE schedule_id BETWEEN 9001 AND 9010
GROUP BY schedule_id ORDER BY schedule_id;
SELECT id, total_slots, available_slots FROM doctor_schedule WHERE id BETWEEN 9001 AND 9010 ORDER BY id;
" > "$OUT_DIR/db-check.txt" 2>&1 || true

redis --bigkeys -i 0.1 > "$OUT_DIR/redis-bigkeys.txt" 2>&1 || true
redis SLOWLOG GET 50 > "$OUT_DIR/redis-slowlog.txt" 2>&1 || true
redis INFO memory > "$OUT_DIR/redis-memory.txt" 2>&1 || true
redis INFO persistence > "$OUT_DIR/redis-persistence.txt" 2>&1 || true
redis INFO stats > "$OUT_DIR/redis-stats.txt" 2>&1 || true

log "done tier=$TIER jmeter_exit=$JMETER_EXIT"
tail -n 5 "$OUT_DIR/jmeter.log" || true
exit "$JMETER_EXIT"
