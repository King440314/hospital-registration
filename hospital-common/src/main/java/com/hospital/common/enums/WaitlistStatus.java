package com.hospital.common.enums;

/**
 * 候补记录状态，对应 waitlist.status。
 * WAITING / NOTIFIED 为有效记录（active_flag=1）；
 * FULFILLED（抢到号）/ CANCELLED（用户取消）为终止态（active_flag=NULL）。
 */
public enum WaitlistStatus {
    WAITING,
    NOTIFIED,
    FULFILLED,
    CANCELLED
}
