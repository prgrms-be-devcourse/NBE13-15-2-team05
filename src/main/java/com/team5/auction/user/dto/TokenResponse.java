package com.team5.auction.user.dto;

public record TokenResponse(
        String accessToken,
        String refreshToken,
        long accessExpiresIn
) {
}
