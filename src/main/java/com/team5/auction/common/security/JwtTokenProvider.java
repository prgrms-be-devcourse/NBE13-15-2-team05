package com.team5.auction.common.security;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.exception.CommonErrorCode;
import com.team5.auction.user.domain.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/**
 * TODO(회원·공통): JWT 발급·검증 구현.
 * - 라이브러리(jjwt 등) 의존성과 application.yml의 jwt.* 설정 키는 구현할 때 추가합니다.
 */
@Component
public class JwtTokenProvider {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";
    public static final String CLAIM_TYPE = "tokenType";
    public static final String CLAIM_ROLE = "role";

    private final SecretKey key;
    private final long accessSeconds;
    private final long refreshSeconds;

    public JwtTokenProvider(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.access-seconds}") long accessSeconds,
            @Value("${jwt.refresh-seconds}") long refreshSeconds) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessSeconds = accessSeconds;
        this.refreshSeconds = refreshSeconds;
    }

    /**
     * 로그인 성공 시 액세스 토큰 발급.
     */
    public String createAccessToken(LoginUser loginUser) {
        return compact(loginUser.id(), TYPE_ACCESS, this.accessSeconds, loginUser.role());
    }

    /**
     * 리프레시 토큰 발급
     */
    public String createRefreshToken(Long userId) {
        return compact(userId, TYPE_REFRESH, this.refreshSeconds, null);
    }

    /**
     * 토큰 검증 후 LoginUser 복원. 유효하지 않으면 BusinessException(UNAUTHORIZED).
     */
    public LoginUser parse(String token) {
        Claims claims = parseWithType(token, TYPE_ACCESS);
        try {
            Object role = claims.get(CLAIM_ROLE);
            if (role == null) {
                throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
            }

            Long userId = Long.valueOf(claims.getSubject());

            return new LoginUser(userId, Role.valueOf(role.toString()));
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
        }
    }

    /**
     * 토큰 검증 후 userId 복원. 유효하지 않으면 BusinessException(UNAUTHORIZED).
     */
    public Long parseRefresh(String token) {
        Claims claims = parseWithType(token, TYPE_REFRESH);
        try {
            return Long.valueOf(claims.getSubject());
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
        }
    }

    private String compact(Long userId, String tokenType, long seconds, Role role) {
        Instant now = Instant.now();

        return Jwts.builder()
                .subject(Long.toString(userId))
                .id(java.util.UUID.randomUUID().toString())
                .claim(CLAIM_TYPE, tokenType)
                .claim(CLAIM_ROLE, role == null ? null : role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(seconds)))
                .signWith(this.key, Jwts.SIG.HS256)
                .compact();
    }

    private Claims parseWithType(String token, String expectedType) {
        if (token == null || token.isBlank()) {
            throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
        }

        try {
            Claims claims =
                    Jwts.parser().verifyWith(this.key).build().parseSignedClaims(token).getPayload();
            Object type = claims.get(CLAIM_TYPE);

            if (!expectedType.equals(type)) {
                throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
            }
            if (claims.getSubject() == null
                    || claims.getSubject().isBlank()
                    || claims.getExpiration() == null) {
                throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
            }
            return claims;
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
        }
    }

    public long getAccessSeconds() {
        return accessSeconds;
    }

    public long getRefreshSeconds() {
        return refreshSeconds;
    }
}
