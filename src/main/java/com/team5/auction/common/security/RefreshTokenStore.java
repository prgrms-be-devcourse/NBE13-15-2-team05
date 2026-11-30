package com.team5.auction.common.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class RefreshTokenStore {

    private final StringRedisTemplate redisTemplate;
    private final JwtTokenProvider jwtTokenProvider;

    private static final String KEY_PREFIX = "refresh:";

    /** 리프레시 토큰 레디스 저장. TTL 지나면 redis가 자동으로 지움 */
    public void save(String refreshToken, Long userId){
        redisTemplate.opsForValue().set(
                key(refreshToken),
                String.valueOf(userId),
                Duration.ofSeconds(jwtTokenProvider.getRefreshSeconds())
        );
    }

    /** 리프레시 토큰 재발급 시에 토큰을 꺼내면서 동시에 지움 */
    public Optional<Long> consume(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return Optional.empty();
        }
        String userId = redisTemplate.opsForValue().getAndDelete(key(refreshToken));
        return Optional.ofNullable(userId).map(Long::valueOf);
    }

    /** 리프레시 토큰 삭제 */
    public void delete(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        redisTemplate.delete(key(refreshToken));
    }

    private String key(String refreshToken) {
        return KEY_PREFIX + sha256(refreshToken);
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256은 모든 자바 런타임이 반드시 지원하므로 실제로는 발생하지 않습니다.
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", e);
        }
    }
}
