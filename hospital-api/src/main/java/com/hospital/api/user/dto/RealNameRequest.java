package com.hospital.api.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class RealNameRequest {

    @NotBlank(message = "真实姓名不能为空")
    @Size(max = 32, message = "真实姓名过长")
    private String realName;

    @NotBlank(message = "身份证号不能为空")
    private String idCard;

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }

    public String getIdCard() {
        return idCard;
    }

    public void setIdCard(String idCard) {
        this.idCard = idCard;
    }
}
