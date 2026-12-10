package com.hospital.api.registration.service;

import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.domain.reservation.ReservationStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 挂号单状态机在持久层的落地。
 * <p>
 * 规则不在本类里定义：合法流转写在 {@link ReservationStatus#canGoTo} 中，
 * 本类只做两件事——① 用规则拦住非法流转（40905）；② 用
 * {@code WHERE id=? AND status=?} 让并发下的流转只成功一次。
 * <p>
 * {@code transit} 返回 false 不是错误，而是"这张单已经被别人处理过了"：
 * 12/11 的延迟消息消费、12/12 的支付回调、12/14 的退号都会遇到重复投递，
 * 调用方按"幂等，什么都不做"处理即可，不要再抛异常（否则 MQ 会无限重试）。
 */
@Service
public class RegistrationStateService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationStateService.class);

    private final RegistrationMapper registrationMapper;

    public RegistrationStateService(RegistrationMapper registrationMapper) {
        this.registrationMapper = registrationMapper;
    }

    /**
     * 状态流转：PENDING_PAY → PAID / CANCELLED / EXPIRED，PAID → REFUNDED / COMPLETED / SUSPENDED。
     *
     * @return true 本次流转生效；false 状态已不是 from（重复消费 / 并发下已被处理）
     * @throws BizException 流转规则不允许（40905）或状态值非法（40001）
     */
    public boolean transit(Long registrationId, String from, String to) {
        ReservationStatus fromStatus = parse(from);
        ReservationStatus toStatus = parse(to);

        if (!fromStatus.canGoTo(toStatus)) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "非法状态流转：" + from + " -> " + to);
        }

        int rows = registrationMapper.transitStatus(registrationId, from, to);
        if (rows == 0) {
            log.info("状态流转未生效（已被处理或当前状态不符）registrationId={} {} -> {}",
                    registrationId, from, to);
            return false;
        }
        log.info("状态流转成功 registrationId={} {} -> {}", registrationId, from, to);
        return true;
    }

    private ReservationStatus parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "状态不能为空");
        }
        try {
            return ReservationStatus.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "未知的挂号单状态：" + raw);
        }
    }
}
