package com.hospital.domain.slot;

import com.hospital.domain.common.Money;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 号源（某个医生、某天、某个时段的可预约池）。
 * 号源是多维的：科室 × 医生 × 日期 × 时段 × 号别，不是标量库存。
 */
public final class Slot implements BookableResource {

    public record SlotId(long value) {}

    public enum Period {
        /** 上午 */
        AM,
        /** 下午 */
        PM
    }

    public enum RegType {
        /** 普通号 */
        NORMAL,
        /** 专家号 */
        EXPERT,
        /** 特需号 */
        SPECIAL
    }

    public enum Status {
        /** 待放号 */
        DRAFT,
        /** 已放号，可预约 */
        OPEN,
        /** 号源已满 */
        FULL,
        /** 已截止 */
        CLOSED,
        /** 停诊 */
        SUSPENDED
    }

    private final SlotId id;
    private final Long doctorId;
    private final Long departmentId;
    private final LocalDate workDate;
    private final Period period;
    private final RegType regType;
    private final int capacity;
    private int available;
    private final Money price;
    private final LocalDateTime openTime;
    private Status status;

    public Slot(SlotId id,
                Long doctorId,
                Long departmentId,
                LocalDate workDate,
                Period period,
                RegType regType,
                int capacity,
                Money price,
                LocalDateTime openTime) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity 必须大于 0");
        }
        this.id = id;
        this.doctorId = doctorId;
        this.departmentId = departmentId;
        this.workDate = workDate;
        this.period = period;
        this.regType = regType;
        this.capacity = capacity;
        this.available = capacity;
        this.price = price;
        this.openTime = openTime;
        this.status = Status.DRAFT;
    }

    @Override
    public Long resourceId() {
        return id.value();
    }

    @Override
    public ResourceType type() {
        return ResourceType.DOCTOR_SLOT;
    }

    /** 能否抢：已放号 + 已到放号时间 + 有余量 */
    public boolean bookable(LocalDateTime now) {
        return status == Status.OPEN && now.isAfter(openTime) && available > 0;
    }

    public void open(LocalDateTime now) {
        if (status == Status.DRAFT && now.isAfter(openTime)) {
            status = Status.OPEN;
        }
    }

    /** 预扣一个号。并发安全由 Redis Lua + DB 唯一索引保证，领域对象只表达规则。 */
    public void hold() {
        if (status != Status.OPEN) {
            throw new IllegalStateException("号源未开放：" + status);
        }
        if (available <= 0) {
            throw new IllegalStateException("号源已满");
        }
        available--;
        if (available == 0) {
            status = Status.FULL;
        }
    }

    /** 回补一个号，幂等。 */
    public void release() {
        if (available >= capacity) {
            return;
        }
        available++;
        if (status == Status.FULL) {
            status = Status.OPEN;
        }
    }

    public void close() {
        this.status = Status.CLOSED;
    }

    public void suspend() {
        this.status = Status.SUSPENDED;
    }

    public int available() {
        return available;
    }

    public int capacity() {
        return capacity;
    }

    public Money price() {
        return price;
    }

    public Status status() {
        return status;
    }

    public LocalDate workDate() {
        return workDate;
    }

    public Period period() {
        return period;
    }

    public RegType regType() {
        return regType;
    }
}
