package com.team5.auction.common.security;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@RequiredArgsConstructor
public class CookieAuthWriter {

    private final JwtTokenProvider jwtTokenProvider;

    public static final String REFRESH = "refreshToken";
    private static final String PATH = "/api/auth";

    public void writeRefresh(HttpServletResponse response, String refreshToken){
        ResponseCookie cookie = ResponseCookie.from(REFRESH, refreshToken) // 이름 밸류
                .httpOnly(true)
                .secure(false)
                .path(PATH)
                .sameSite("Lax")
                .maxAge(Duration.ofSeconds(jwtTokenProvider.getRefreshSeconds()))
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public void clearRefresh(HttpServletResponse response){
        ResponseCookie cookie = ResponseCookie.from(REFRESH, "")
                .httpOnly(true)
                .secure(false)
                .path(PATH)
                .sameSite("Lax")
                .maxAge(Duration.ZERO)
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

}
