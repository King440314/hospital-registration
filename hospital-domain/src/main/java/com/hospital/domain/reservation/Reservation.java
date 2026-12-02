package com.hospital.domain.reservation;

import java.time.LocalDateTime;

/**
 * 挂号单（预占记录）。
 * 状态只能通过实体内部方法流转，禁止外部 setStatus。
 */
public final class Reservation {

    private final String orderNo;
    private final Long userId;
    private final Long scheduleId;
    private final LocalDateTime expireTime;
    private ReservationStatus status;
    private Integer queueNo;

    public Reservation(String orderNo,
                       Long userId,
                       Long scheduleId,
                       LocalDateTime expireTime) {
        this.orderNo = orderNo;
        this.userId = userId;
        this.scheduleId = scheduleId;
        this.expireTime = expireTime;
        this.status = ReservationStatus.PENDING_PAY;
    }

    /** 唯一的状态出口。 */
    private void transitionTo(ReservationStatus next) {
        if (!status.canGoTo(next)) {
            throw new IllegalStateException("非法状态流转：" + status + " -> " + next);
        }
        this.status = next;
    }

    public void pay(int queueNo) {
        if (this.queueNo != null) {
            return; // 幂等：重复支付不重复分配就诊序号
        }
        transitionTo(ReservationStatus.PAID);
        this.queueNo = queueNo;
    }

    public void cancel(boolean paid) {
        transitionTo(paid ? ReservationStatus.REFUNDED : ReservationStatus.CANCELLED);
    }

    public void expireIfTimeout(LocalDateTime now) {
        if (status == ReservationStatus.PENDING_PAY && now.isAfter(expireTime)) {
            transitionTo(ReservationStatus.EXPIRED);
        }
    }

    public void complete() {
        transitionTo(ReservationStatus.COMPLETED);
    }

    public void suspend() {
        transitionTo(ReservationStatus.SUSPENDED);
    }

    public String orderNo() {
        return orderNo;
    }

    public Long userId() {
        return userId;
    }

    public Long scheduleId() {
        return scheduleId;
    }

    public ReservationStatus status() {
        return status;
    }

    public Integer queueNo() {
        return queueNo;
    }

    public LocalDateTime expireTime() {
        return expireTime;
    }
}
