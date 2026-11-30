package com.team5.auction.user.dto;

public record LoginResponse(
        String accessToken,

        String tokenType,

        long expiresIn
) {
    public static LoginResponse from(TokenResponse tokenResponse){
        return new LoginResponse(
                tokenResponse.accessToken(),
                "Bearer",
                tokenResponse.accessExpiresIn());
    }
}
