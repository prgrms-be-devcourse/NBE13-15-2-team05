package com.team5.auction.common.security;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.exception.CommonErrorCode;
import com.team5.auction.user.domain.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenProviderTest {

    private static final String SECRET = "test-secret-key-must-be-at-least-32-bytes-long";
    private static final String OTHER_SECRET = "another-secret-key-also-at-least-32-bytes";
    private static final long ACCESS_SECONDS = 1800;
    private static final long REFRESH_SECONDS = 1_209_600;

    private final JwtTokenProvider provider = new JwtTokenProvider(SECRET, ACCESS_SECONDS, REFRESH_SECONDS);

    // ===== 액세스 토큰 =====

    @ParameterizedTest
    @EnumSource(Role.class)
    void 액세스_토큰을_검증하면_같은_id와_role이_나온다(Role role) {
        String token = provider.createAccessToken(new LoginUser(7L, role));

        assertThat(provider.parse(token)).isEqualTo(new LoginUser(7L, role));
    }

    @Test
    void 만료된_액세스_토큰은_UNAUTHORIZED() {
        // 만료 시간을 음수로 주면 발급 순간 이미 만료된 토큰이 만들어집니다.
        JwtTokenProvider expired = new JwtTokenProvider(SECRET, -60, REFRESH_SECONDS);
        String token = expired.createAccessToken(new LoginUser(1L, Role.USER));

        assertUnauthorized(() -> provider.parse(token));
    }

    @Test
    void 다른_시크릿으로_서명한_액세스_토큰은_UNAUTHORIZED() {
        JwtTokenProvider other = new JwtTokenProvider(OTHER_SECRET, ACCESS_SECONDS, REFRESH_SECONDS);
        String token = other.createAccessToken(new LoginUser(1L, Role.ADMIN));

        assertUnauthorized(() -> provider.parse(token));
    }

    @Test
    void payload를_바꿔치기한_토큰은_UNAUTHORIZED() {
        // 일반 유저 토큰의 서명은 그대로 두고, payload만 운영자 토큰의 것으로 교체합니다.
        String[] user = provider.createAccessToken(new LoginUser(1L, Role.USER)).split("\\.");
        String[] admin = provider.createAccessToken(new LoginUser(2L, Role.ADMIN)).split("\\.");
        String forged = user[0] + "." + admin[1] + "." + user[2];

        assertUnauthorized(() -> provider.parse(forged));
    }

    @Test
    void null_공백_JWT가_아닌_문자열은_UNAUTHORIZED() {
        assertUnauthorized(() -> provider.parse(null));
        assertUnauthorized(() -> provider.parse("   "));
        assertUnauthorized(() -> provider.parse("not-a-jwt"));
        assertUnauthorized(() -> provider.parseRefresh(null));
        assertUnauthorized(() -> provider.parseRefresh("not-a-jwt"));
    }

    @Test
    void role_클레임이_없는_액세스_토큰은_UNAUTHORIZED() {
        String token = signedToken(SECRET)
                .claim(JwtTokenProvider.CLAIM_TYPE, JwtTokenProvider.TYPE_ACCESS)
                .compact();

        assertUnauthorized(() -> provider.parse(token));
    }

    @Test
    void tokenType_클레임이_없는_토큰은_500이_아닌_UNAUTHORIZED() {
        // tokenType이 null일 때 toString()으로 NPE가 나던 문제의 회귀 테스트
        String token = signedToken(SECRET)
                .claim(JwtTokenProvider.CLAIM_ROLE, Role.USER.name())
                .compact();

        assertUnauthorized(() -> provider.parse(token));
        assertUnauthorized(() -> provider.parseRefresh(token));
    }

    // ===== refresh 토큰 =====

    @Test
    void refresh_토큰을_검증하면_같은_userId가_나온다() {
        String token = provider.createRefreshToken(7L);

        assertThat(provider.parseRefresh(token)).isEqualTo(7L);
    }

    @Test
    void refresh_토큰에는_role이_없고_tokenType은_refresh다() {
        String token = provider.createRefreshToken(7L);

        Claims claims = readClaims(token);
        assertThat(claims.get(JwtTokenProvider.CLAIM_TYPE)).isEqualTo(JwtTokenProvider.TYPE_REFRESH);
        assertThat(claims.get(JwtTokenProvider.CLAIM_ROLE)).isNull();
        assertThat(claims.getSubject()).isEqualTo("7");
    }

    @Test
    void 만료된_refresh_토큰은_UNAUTHORIZED() {
        JwtTokenProvider expired = new JwtTokenProvider(SECRET, ACCESS_SECONDS, -60);
        String token = expired.createRefreshToken(1L);

        assertUnauthorized(() -> provider.parseRefresh(token));
    }

    @Test
    void 다른_시크릿으로_서명한_refresh_토큰은_UNAUTHORIZED() {
        JwtTokenProvider other = new JwtTokenProvider(OTHER_SECRET, ACCESS_SECONDS, REFRESH_SECONDS);
        String token = other.createRefreshToken(1L);

        assertUnauthorized(() -> provider.parseRefresh(token));
    }

    @Test
    void 같은_회원에게_연속으로_발급해도_서로_다른_refresh_토큰이다() {
        // jti 덕분에 같은 초에 발급해도 토큰이 달라야 DB에 해시를 저장할 때 충돌하지 않습니다.
        String first = provider.createRefreshToken(7L);
        String second = provider.createRefreshToken(7L);

        assertThat(first).isNotEqualTo(second);
    }

    // ===== 토큰 종류 구분 =====

    @Test
    void refresh_토큰을_액세스_자리에_넣으면_UNAUTHORIZED() {
        // 필터에 refresh 토큰을 넣어 API를 호출하는 것을 막습니다.
        String refresh = provider.createRefreshToken(7L);

        assertUnauthorized(() -> provider.parse(refresh));
    }

    @Test
    void 액세스_토큰을_refresh_자리에_넣으면_UNAUTHORIZED() {
        // 액세스 토큰으로 새 refresh 토큰을 발급받는 것을 막습니다.
        String access = provider.createAccessToken(new LoginUser(7L, Role.USER));

        assertUnauthorized(() -> provider.parseRefresh(access));
    }

    // ===== 만료 시간 =====

    @Test
    void 설정한_만료_시간을_돌려준다() {
        assertThat(provider.getAccessSeconds()).isEqualTo(ACCESS_SECONDS);
        assertThat(provider.getRefreshSeconds()).isEqualTo(REFRESH_SECONDS);
    }

    @Test
    void 토큰의_만료_시각이_설정한_만료_시간만큼_뒤다() {
        Claims access = readClaims(provider.createAccessToken(new LoginUser(1L, Role.USER)));
        Claims refresh = readClaims(provider.createRefreshToken(1L));

        assertThat(secondsBetween(access)).isEqualTo(ACCESS_SECONDS);
        assertThat(secondsBetween(refresh)).isEqualTo(REFRESH_SECONDS);
    }

    // ===== 도우미 =====

    private SecretKey key(String secret) {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /** 클레임을 직접 정할 수 있는, 서명된 정상 토큰의 기본 틀. */
    private JwtBuilder signedToken(String secret) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject("1")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(3600)))
                .signWith(key(secret), Jwts.SIG.HS256);
    }

    /** 테스트에서 토큰 내용을 직접 확인할 때 사용합니다. */
    private Claims readClaims(String token) {
        return Jwts.parser().verifyWith(key(SECRET)).build().parseSignedClaims(token).getPayload();
    }

    private long secondsBetween(Claims claims) {
        return (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000;
    }

    private void assertUnauthorized(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException)e).getErrorCode())
                .isEqualTo(CommonErrorCode.UNAUTHORIZED);
    }
}