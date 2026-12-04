package com.hospital.api.user.dto;

public record LoginResponse(String token, long expiresIn, Long userId, boolean realNameVerified) {
}
