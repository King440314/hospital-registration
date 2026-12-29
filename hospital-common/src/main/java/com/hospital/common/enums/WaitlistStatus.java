package com.hospital.common.enums;

/**
 * 候补记录状态，对应 waitlist.status。
 * WAITING / NOTIFIED 为有效记录（active_flag=1）；
 * FULFILLED（抢到号）/ CANCELLED（用户取消）为终止态（active_flag=NULL）。
 */
public enum WaitlistStatus {
    /** 排队中 */
    WAITING,
    /** 已通知，处于捡漏窗口内 */
    NOTIFIED,
    /** 已抢到号 */
    FULFILLED,
    /** 用户取消候补 */
    CANCELLED
}
