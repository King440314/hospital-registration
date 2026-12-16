package com.hospital.admin.registration.model;

/**
 * sys_user 爽约计数与信用分投影。
 */
public class UserCounterRow {

    private Integer noShowCount;
    private Integer creditScore;

    public Integer getNoShowCount() {
        return noShowCount;
    }

    public void setNoShowCount(Integer noShowCount) {
        this.noShowCount = noShowCount;
    }

    public Integer getCreditScore() {
        return creditScore;
    }

    public void setCreditScore(Integer creditScore) {
        this.creditScore = creditScore;
    }
}
