package com.hospital.admin.registration.service;

import com.hospital.admin.registration.dto.NoShowResponse;
import com.hospital.admin.registration.mapper.AdminNoShowMapper;
import com.hospital.admin.registration.model.RegistrationRow;
import com.hospital.admin.registration.model.UserCounterRow;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.web.UserContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 爽约标记 + 黑名单自动判定。
 * <p>
 * 规则：
 * <ul>
 *   <li>只有已支付（PAID）且就诊日期已结束（work_date &lt; 今天）的挂号单可标记；</li>
 *   <li>事务内：锁用户行 → 状态守卫 PAID→NO_SHOW、active_flag=NULL → 插 no_show_record
 *       → sys_user 爽约次数 +1、信用分扣减（下限 0）→ 达到阈值且无生效黑名单则自动拉黑 90 天；</li>
 *   <li>已是 NO_SHOW 幂等返回当前计数与黑名单状态，不重复计数；</li>
 *   <li>同一用户并发标记不同单靠用户行锁串行化；同一单并发靠 status 守卫 + uk_order_no 兜底。</li>
 * </ul>
 */
@Service
public class NoShowService {

    private static final Logger log = LoggerFactory.getLogger(NoShowService.class);

    private static final String ROLE_ADMIN = "ADMIN";
    private static final String STATUS_PAID = "PAID";
    private static final String STATUS_NO_SHOW = "NO_SHOW";
    private static final String BLACKLIST_REASON = "NO_SHOW_3_TIMES";
    private static final int MAX_REASON_LENGTH = 64;

    private final AdminNoShowMapper mapper;
    private final TransactionTemplate transactionTemplate;

    private final int creditDeduct;
    private final int blacklistThreshold;
    private final int blacklistDays;

    public NoShowService(AdminNoShowMapper mapper,
                         TransactionTemplate transactionTemplate,
                         @Value("${hospital.no-show.credit-deduct:10}") int creditDeduct,
                         @Value("${hospital.no-show.blacklist-threshold:3}") int blacklistThreshold,
                         @Value("${hospital.no-show.blacklist-days:90}") int blacklistDays) {
        this.mapper = mapper;
        this.transactionTemplate = transactionTemplate;
        this.creditDeduct = creditDeduct;
        this.blacklistThreshold = blacklistThreshold;
        this.blacklistDays = blacklistDays;
    }

    /**
     * 标记爽约。重复标记同一单幂等；状态非法 40905；单号不存在 40400；非管理员 40300。
     */
    public NoShowResponse markNoShow(String orderNo, String rawReason) {
        requireAdmin();
        if (orderNo == null || orderNo.isBlank()) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "单号不能为空");
        }
        String reason = normalizeReason(rawReason);

        RegistrationRow reg = mapper.selectByOrderNo(orderNo);
        if (reg == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "挂号单不存在");
        }
        if (STATUS_NO_SHOW.equals(reg.getStatus())) {
            log.info("重复标记爽约，幂等返回 orderNo={} userId={}", orderNo, reg.getUserId());
            return currentResponse(reg);
        }
        if (!STATUS_PAID.equals(reg.getStatus())) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE,
                    "只有已支付的挂号单可标记爽约，当前状态：" + reg.getStatus());
        }
        if (reg.getWorkDate() == null || !reg.getWorkDate().isBefore(LocalDate.now())) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "就诊日期尚未结束，不能标记爽约");
        }

        Long operatorId = UserContext.userId();
        // 截掉纳秒：MySQL DATETIME(0) 存储时会对小数秒四舍五入，截断后响应值与落库值保持一致
        LocalDateTime now = LocalDateTime.now().withNano(0);
        NoShowOutcome outcome = transactionTemplate.execute(status -> {
            // 事务内第一句：锁用户行，串行化同一用户的爽约计数与黑名单判定
            Long locked = mapper.lockUser(reg.getUserId());
            if (locked == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "用户不存在");
            }
            int updated = mapper.markNoShow(reg.getId());
            if (updated == 0) {
                // 并发下已被其他请求处理
                return null;
            }
            mapper.insertNoShowRecord(reg.getOrderNo(), reg.getUserId(), reg.getScheduleId(),
                    reg.getDoctorId(), reg.getDepartmentId(), reg.getWorkDate(), reg.getPeriod(),
                    reason, operatorId);
            mapper.incrementNoShow(reg.getUserId(), creditDeduct);

            UserCounterRow counters = mapper.selectUserCounters(reg.getUserId());
            int noShowCount = counters.getNoShowCount() == null ? 0 : counters.getNoShowCount();
            int creditScore = counters.getCreditScore() == null ? 0 : counters.getCreditScore();

            LocalDateTime expireTime = mapper.selectActiveBlacklistExpire(reg.getUserId(), now);
            if (noShowCount >= blacklistThreshold && expireTime == null) {
                expireTime = now.plusDays(blacklistDays);
                mapper.insertBlacklist(reg.getUserId(), BLACKLIST_REASON, expireTime);
                log.info("爽约累计达标自动拉黑 userId={} noShowCount={} expireTime={}",
                        reg.getUserId(), noShowCount, expireTime);
            }
            return new NoShowOutcome(noShowCount, creditScore, expireTime);
        });

        if (outcome == null) {
            RegistrationRow latest = mapper.selectByOrderNo(orderNo);
            if (latest != null && STATUS_NO_SHOW.equals(latest.getStatus())) {
                log.info("并发标记爽约，幂等返回 orderNo={} userId={}", orderNo, latest.getUserId());
                return currentResponse(latest);
            }
            throw BizException.of(ErrorCode.ILLEGAL_STATE,
                    "订单状态已变化，请刷新后重试：" + (latest == null ? "已删除" : latest.getStatus()));
        }

        log.info("爽约标记成功 orderNo={} userId={} operator={} noShowCount={} creditScore={} blacklisted={}",
                orderNo, reg.getUserId(), operatorId, outcome.noShowCount, outcome.creditScore,
                outcome.blacklistExpireTime != null);
        return new NoShowResponse(orderNo, STATUS_NO_SHOW, outcome.noShowCount, outcome.creditScore,
                outcome.blacklistExpireTime != null, outcome.blacklistExpireTime);
    }

    /** 幂等返回当前用户计数与生效黑名单状态 */
    private NoShowResponse currentResponse(RegistrationRow reg) {
        UserCounterRow counters = mapper.selectUserCounters(reg.getUserId());
        LocalDateTime expireTime = mapper.selectActiveBlacklistExpire(reg.getUserId(), LocalDateTime.now());
        return new NoShowResponse(reg.getOrderNo(), STATUS_NO_SHOW,
                counters == null ? 0 : counters.getNoShowCount(),
                counters == null ? 0 : counters.getCreditScore(),
                expireTime != null, expireTime);
    }

    private String normalizeReason(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String reason = raw.trim();
        if (reason.length() > MAX_REASON_LENGTH) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "爽约原因不能超过 " + MAX_REASON_LENGTH + " 个字符");
        }
        return reason;
    }

    private void requireAdmin() {
        if (!ROLE_ADMIN.equals(UserContext.role())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "仅管理员可标记爽约");
        }
    }

    private record NoShowOutcome(int noShowCount, int creditScore, LocalDateTime blacklistExpireTime) {
    }
}
