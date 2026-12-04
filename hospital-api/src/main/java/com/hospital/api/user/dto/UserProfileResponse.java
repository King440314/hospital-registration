package com.hospital.api.user.dto;

/**
 * 当前用户信息。手机号、姓名、身份证均脱敏返回。
 */
public record UserProfileResponse(Long userId,
                                  String phone,
                                  String realName,
                                  String idCard,
                                  boolean realNameVerified,
                                  Integer creditScore,
                                  Integer noShowCount) {
}
