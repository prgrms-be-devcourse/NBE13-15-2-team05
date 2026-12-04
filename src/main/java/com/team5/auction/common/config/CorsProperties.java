package com.team5.auction.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** application.yml의 auth.cors.* 설정. 프론트 주소가 정해지면 코드 수정 없이 이 값만 바꿉니다. */
@ConfigurationProperties(prefix = "auth.cors")
public record CorsProperties(
        List<String> allowedOrigins
) {
}
