package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.registration.dto.RegistrationLimitCounts;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.user.mapper.SysUserMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 限购规则唯一实现：同医生同日 ≤ N、同科室同日 ≤ N、同日总数 ≤ N。
 * <p>
 * 计数口径固定为 {@code active_flag = 1}：待支付 / 已支付 / 已完成占名额，
 * 取消 / 过期 / 退号 / 爽约（active_flag=NULL）不占名额。
 * 同医生按"医生 + 就诊日"计，AM/PM 合并计算。
 * <p>
 * 两处调用：
 * <ul>
 *   <li>{@link PrepareService} 调 {@link #checkLimits} 做前置体验校验；</li>
 *   <li>{@link OrderService} 在下单事务内调 {@link #lockAndCheckLimits} 做权威复检：
 *       先 {@code SELECT ... FOR UPDATE} 锁用户行，把同一用户的并发下单串行化，
 *       再计数。只在 prepare 校验存在 TOCTOU：用户可先拿多个 token 再并发下单突破限购。</li>
 * </ul>
 */
@Service
public class RegistrationLimitService {

    private final RegistrationMapper registrationMapper;
    private final SysUserMapper userMapper;
    private final int dailyLimit;
    private final int sameDoctorLimit;
    private final int sameDepartmentLimit;

    public RegistrationLimitService(RegistrationMapper registrationMapper,
                                    SysUserMapper userMapper,
                                    @Value("${hospital.limit.daily:3}") int dailyLimit,
                                    @Value("${hospital.limit.same-doctor:1}") int sameDoctorLimit,
                                    @Value("${hospital.limit.same-department:1}") int sameDepartmentLimit) {
        this.registrationMapper = registrationMapper;
        this.userMapper = userMapper;
        this.dailyLimit = dailyLimit;
        this.sameDoctorLimit = sameDoctorLimit;
        this.sameDepartmentLimit = sameDepartmentLimit;
    }

    /** 只读校验：prepare 预检 / 下单复检共用。超限抛 40903。 */
    public void checkLimits(Long userId, ScheduleVO slot) {
        // 12/23 优化：三条 COUNT 合并为一条 SQL（次数从 3 次降到 1 次，规则与错误文案不变）
        RegistrationLimitCounts counts = registrationMapper.countActiveByDateAndScope(
                userId, slot.getDoctorId(), slot.getDepartmentId(), slot.getWorkDate());
        if (counts.getDoctorCount() >= sameDoctorLimit) {
            throw BizException.of(ErrorCode.LIMIT_EXCEEDED,
                    "同一医生同一天只能挂 " + sameDoctorLimit + " 个号");
        }
        if (counts.getDepartmentCount() >= sameDepartmentLimit) {
            throw BizException.of(ErrorCode.LIMIT_EXCEEDED,
                    "同一科室同一天只能挂 " + sameDepartmentLimit + " 个号");
        }
        if (counts.getDayCount() >= dailyLimit) {
            throw BizException.of(ErrorCode.LIMIT_EXCEEDED,
                    "同一天最多挂 " + dailyLimit + " 个号");
        }
    }

    /**
     * 下单事务内调用：先锁用户行，再复检限购。
     * <p>
     * 必须是事务内第一条语句：锁等待结束后，后续 count 的一致性读（REPEATABLE READ）
     * 才建立在拿到锁之后的 read view 上，能看到前一个并发下单已提交的数据。
     */
    public void lockAndCheckLimits(Long userId, ScheduleVO slot) {
        userMapper.lockById(userId);
        checkLimits(userId, slot);
    }
}
