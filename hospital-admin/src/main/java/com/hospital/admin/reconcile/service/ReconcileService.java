package com.hospital.admin.reconcile.service;

import com.hospital.admin.reconcile.dto.ReconcileDiffVO;
import com.hospital.admin.reconcile.dto.ReconcileResultVO;
import com.hospital.admin.reconcile.mapper.AdminReconcileMapper;
import com.hospital.admin.reconcile.model.ScheduleReconcileRow;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.stock.SlotStockRepository;
import com.hospital.common.web.UserContext;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 库存对账：DB 基准（total_slots - 有效单数）vs Redis 快照。
 * <p>
 * 核心约束：
 * <ol>
 *   <li>DB 优先：dbExpected = total_slots - count(active_flag=1)；stored available_slots 与公式不符时
 *       按公式修复（乐观锁 version+1），绝不根据 Redis 反推 DB；</li>
 *   <li>Redis 修复走 {@code preheat(force=true)}：同时恢复 stock / stock:init / TTL；</li>
 *   <li>定时 Job 连续 confirmTimes 轮看到相同差异才修复，避免把抢号“先 Redis 后 DB”或
 *       退号“先 DB 后 Redis”的在途临时差异误修掉；</li>
 *   <li>管理端手动接口：repair=true 立即修复，repair=false 只检测（action=ALERT_ONLY）；</li>
 *   <li>并发保护：ReentrantLock，Job tryLock 失败跳过，手动接口返回 40905；</li>
 *   <li>告警：RECONCILE_ALERT 日志 + Micrometer counters/gauge；修复写 reconcile_record 审计。</li>
 * </ol>
 */
@Service
public class ReconcileService {

    private static final Logger log = LoggerFactory.getLogger(ReconcileService.class);

    private static final String ROLE_ADMIN = "ADMIN";
    private static final String OP_JOB = "job";
    private static final String ACTION_FIXED_REDIS = "FIXED_BY_RECONCILE";
    private static final String ACTION_FIXED_DB = "FIXED_DB_BY_RECONCILE";
    private static final String ACTION_FIXED_BOTH = "FIXED_DB_AND_REDIS";
    private static final String ACTION_ALERT_ONLY = "ALERT_ONLY";
    private static final String ALERT_LEVEL_ERROR = "ERROR";
    private static final String ALERT_LEVEL_WARN = "WARN";

    private final AdminReconcileMapper mapper;
    private final SlotStockRepository stockRepository;
    private final TransactionTemplate transactionTemplate;
    private final MeterRegistry meterRegistry;

    private final int confirmTimes;
    private final int alertDiffThreshold;
    private final int scopeDays;

    private final ReentrantLock lock = new ReentrantLock();
    private final Map<Long, PendingState> pending = new ConcurrentHashMap<>();
    private final AtomicLong currentDiffSchedules = new AtomicLong();

    public ReconcileService(AdminReconcileMapper mapper,
                            SlotStockRepository stockRepository,
                            TransactionTemplate transactionTemplate,
                            MeterRegistry meterRegistry,
                            @Value("${hospital.reconcile.confirm-times:2}") int confirmTimes,
                            @Value("${hospital.reconcile.alert-diff-threshold:3}") int alertDiffThreshold,
                            @Value("${hospital.reconcile.scope-days:1}") int scopeDays) {
        this.mapper = mapper;
        this.stockRepository = stockRepository;
        this.transactionTemplate = transactionTemplate;
        this.meterRegistry = meterRegistry;
        this.confirmTimes = Math.max(1, confirmTimes);
        this.alertDiffThreshold = Math.max(1, alertDiffThreshold);
        this.scopeDays = Math.max(0, scopeDays);
        Gauge.builder("hospital.reconcile.diff.schedules", currentDiffSchedules, AtomicLong::get)
                .description("Unresolved stock differences after last reconcile round")
                .register(meterRegistry);
    }

    // ------------------------------------------------------------------
    // 管理端手动对账
    // ------------------------------------------------------------------

    public ReconcileResultVO reconcileByWorkDate(LocalDate workDate, boolean repair) {
        requireAdmin();
        if (workDate == null) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "workDate 不能为空");
        }
        if (!lock.tryLock()) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "对账任务正在执行，请稍后重试");
        }
        try {
            List<ScheduleReconcileRow> rows = mapper.selectCandidatesByWorkDate(workDate);
            String operator = "admin:" + UserContext.userId();
            List<ReconcileDiffVO> diffs = new ArrayList<>();
            long unresolved = 0;
            for (ScheduleReconcileRow row : rows) {
                Analysis a = analyze(row);
                if (a.kind == Kind.OK) {
                    pending.remove(row.getId());
                    continue;
                }
                recordDiffMetric(a.kind);
                alertLog(a, 0);

                String action;
                if (!repair) {
                    action = ACTION_ALERT_ONLY;
                    unresolved++;
                } else {
                    RepairOutcome outcome = repair(row, a, operator);
                    if (outcome == null) {
                        action = ACTION_ALERT_ONLY;
                        unresolved++;
                    } else {
                        action = outcome.action;
                        if (!outcome.fullyFixed) {
                            unresolved++;
                        } else {
                            pending.remove(row.getId());
                        }
                    }
                }
                diffs.add(new ReconcileDiffVO(row.getId(), a.dbExpected, a.redisBefore, a.diff, action));
            }
            currentDiffSchedules.set(unresolved);
            log.info("手动对账完成 workDate={} checked={} diffCount={} repair={} operator={} unresolved={}",
                    workDate, rows.size(), diffs.size(), repair, operator, unresolved);
            return new ReconcileResultVO(workDate.toString(), rows.size(), diffs.size(), diffs);
        } finally {
            lock.unlock();
        }
    }

    // ------------------------------------------------------------------
    // 定时 Job 一轮
    // ------------------------------------------------------------------

    public void runScheduledRound() {
        if (!lock.tryLock()) {
            log.info("对账任务正在执行，跳过本轮定时对账");
            return;
        }
        try {
            List<ScheduleReconcileRow> rows = mapper.selectJobCandidates(scopeDays);
            Set<Long> seen = new HashSet<>();
            long unresolved = 0;
            for (ScheduleReconcileRow row : rows) {
                seen.add(row.getId());
                Analysis a = analyze(row);
                if (a.kind == Kind.OK) {
                    pending.remove(row.getId());
                    continue;
                }
                recordDiffMetric(a.kind);
                PendingState state = pending.compute(row.getId(), (id, old) ->
                        old != null && old.signature.equals(a.signature)
                                ? new PendingState(old.signature, old.count + 1)
                                : new PendingState(a.signature, 1));

                boolean severe = a.kind == Kind.DB_INCONSISTENT || a.kind == Kind.REDIS_OVER;
                boolean thresholdExceeded = a.diff != null && Math.abs(a.diff) > alertDiffThreshold;
                boolean confirmed = state.count >= confirmTimes;

                if (severe || thresholdExceeded || confirmed) {
                    alertLog(a, state.count);
                } else {
                    log.warn("RECONCILE_PENDING kind={} scheduleId={} dbExpected={} storedDb={} redisBefore={} diff={} round={}/{}",
                            a.kind, row.getId(), a.dbExpected, a.storedDb, a.redisBefore, a.diff,
                            state.count, confirmTimes);
                }

                if (confirmed) {
                    RepairOutcome outcome = repair(row, a, OP_JOB);
                    if (outcome == null || !outcome.fullyFixed) {
                        unresolved++;
                    } else {
                        pending.remove(row.getId());
                    }
                } else {
                    unresolved++;
                }
            }
            pending.keySet().retainAll(seen);
            currentDiffSchedules.set(unresolved);
            log.info("定时对账完成 candidates={} unresolved={} pending={}",
                    rows.size(), unresolved, pending.size());
        } catch (Exception ex) {
            log.error("定时对账执行失败", ex);
        } finally {
            lock.unlock();
        }
    }

    // ------------------------------------------------------------------
    // 分析 / 修复
    // ------------------------------------------------------------------

    private Analysis analyze(ScheduleReconcileRow row) {
        int total = row.getTotalSlots() == null ? 0 : row.getTotalSlots();
        long active = row.getActiveCount() == null ? 0L : row.getActiveCount();
        int rawExpected = total - (int) active;
        int expected = Math.max(0, rawExpected);
        int stored = row.getAvailableSlots() == null ? 0 : row.getAvailableSlots();
        boolean overSold = rawExpected < 0;

        Integer redisBefore = stockRepository.remaining(row.getId());
        boolean initExists = stockRepository.preheated(row.getId());

        Kind kind;
        if (overSold || stored != expected) {
            kind = Kind.DB_INCONSISTENT;
        } else if (redisBefore == null) {
            kind = Kind.REDIS_MISSING;
        } else if (redisBefore < 0 || redisBefore > total || redisBefore > expected) {
            kind = Kind.REDIS_OVER;
        } else if (redisBefore < expected) {
            kind = Kind.REDIS_SHORT;
        } else if (!initExists) {
            kind = Kind.REDIS_INIT_MISSING;
        } else {
            kind = Kind.OK;
        }
        Integer diff = redisBefore == null ? null : expected - redisBefore;
        String level = (kind == Kind.DB_INCONSISTENT || kind == Kind.REDIS_OVER)
                ? ALERT_LEVEL_ERROR : ALERT_LEVEL_WARN;
        String signature = kind.name() + "|" + expected + "|" + stored + "|" + redisBefore + "|" + initExists;
        return new Analysis(kind, expected, stored, redisBefore, initExists, diff, level, signature, row.getId());
    }

    private RepairOutcome repair(ScheduleReconcileRow row, Analysis a, String operator) {
        boolean needDbFix = a.kind == Kind.DB_INCONSISTENT;
        boolean needRedisFix = a.redisBefore == null || !a.initExists || a.redisBefore != a.dbExpected;

        boolean dbFixed = false;
        boolean redisFixed = false;

        if (needDbFix) {
            int version = row.getVersion() == null ? 0 : row.getVersion();
            Integer updated = transactionTemplate.execute(status ->
                    mapper.updateAvailableSlots(row.getId(), a.dbExpected, version));
            if (updated == null || updated == 0) {
                log.warn("对账修复 DB 跳过：version 冲突 scheduleId={} version={}", row.getId(), version);
                return null;
            }
            dbFixed = true;
        }

        if (needRedisFix) {
            try {
                boolean written = stockRepository.preheat(row.getId(), a.dbExpected,
                        SlotStockRepository.deadlineOf(row.getWorkDate()), true);
                redisFixed = written;
                if (!written) {
                    log.warn("对账修复 Redis 未写入（force=true 应写入）scheduleId={}", row.getId());
                }
            } catch (Exception ex) {
                log.error("对账修复 Redis 失败 scheduleId={} 等下一轮重试", row.getId(), ex);
            }
        }

        if (!dbFixed && !redisFixed) {
            return null;
        }

        String action;
        if (dbFixed && redisFixed) {
            action = ACTION_FIXED_BOTH;
        } else if (dbFixed) {
            action = ACTION_FIXED_DB;
        } else {
            action = ACTION_FIXED_REDIS;
        }
        boolean fullyFixed = (!needDbFix || dbFixed) && (!needRedisFix || redisFixed);
        Integer redisAfter = redisFixed ? Integer.valueOf(a.dbExpected) : a.redisBefore;

        insertAuditSafely(row, a, action, redisAfter, operator);
        meterRegistry.counter("hospital.reconcile.repairs", "action", action).increment();
        log.info("对账修复完成 scheduleId={} kind={} action={} dbExpected={} storedBefore={} redisBefore={} redisAfter={} operator={} fullyFixed={}",
                row.getId(), a.kind, action, a.dbExpected, a.storedDb, a.redisBefore, redisAfter, operator, fullyFixed);
        return new RepairOutcome(action, fullyFixed);
    }

    private void insertAuditSafely(ScheduleReconcileRow row, Analysis a, String action,
                                   Integer redisAfter, String operator) {
        try {
            mapper.insertReconcileRecord(row.getId(), row.getWorkDate(), a.dbExpected, a.storedDb,
                    a.redisBefore, redisAfter, a.diff, action, a.alertLevel, operator);
        } catch (Exception ex) {
            log.error("对账审计写入失败 scheduleId={} action={} dbExpected={} storedBefore={} redisBefore={} redisAfter={} diff={} operator={}",
                    row.getId(), action, a.dbExpected, a.storedDb, a.redisBefore, redisAfter, a.diff, operator, ex);
        }
    }

    private void recordDiffMetric(Kind kind) {
        meterRegistry.counter("hospital.reconcile.diffs", "type", kind.name().toLowerCase()).increment();
    }

    private void alertLog(Analysis a, int round) {
        String message = String.format(
                "RECONCILE_ALERT kind=%s scheduleId=%d dbExpected=%d storedDb=%d redisBefore=%s diff=%s round=%d",
                a.kind, a.scheduleId, a.dbExpected, a.storedDb, a.redisBefore, a.diff, round);
        if (ALERT_LEVEL_ERROR.equals(a.alertLevel)) {
            log.error(message);
        } else {
            log.warn(message);
        }
    }

    private void requireAdmin() {
        if (!ROLE_ADMIN.equals(UserContext.role())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "仅管理员可执行对账");
        }
    }

    private enum Kind {
        /** 一致 */
        OK,
        /** DB available_slots 列与公式不一致 */
        DB_INCONSISTENT,
        /** Redis 库存 key 缺失 */
        REDIS_MISSING,
        /** Redis 余量高于 DB 基准 */
        REDIS_OVER,
        /** Redis 余量低于 DB 基准 */
        REDIS_SHORT,
        /** Redis 预热标记缺失 */
        REDIS_INIT_MISSING
    }

    private record PendingState(String signature, int count) {
    }

    private record RepairOutcome(String action, boolean fullyFixed) {
    }

    private static final class Analysis {
        final Kind kind;
        final int dbExpected;
        final int storedDb;
        final Integer redisBefore;
        final boolean initExists;
        final Integer diff;
        final String alertLevel;
        final String signature;
        final long scheduleId;

        Analysis(Kind kind, int dbExpected, int storedDb, Integer redisBefore, boolean initExists,
                 Integer diff, String alertLevel, String signature, long scheduleId) {
            this.kind = kind;
            this.dbExpected = dbExpected;
            this.storedDb = storedDb;
            this.redisBefore = redisBefore;
            this.initExists = initExists;
            this.diff = diff;
            this.alertLevel = alertLevel;
            this.signature = signature;
            this.scheduleId = scheduleId;
        }
    }
}
