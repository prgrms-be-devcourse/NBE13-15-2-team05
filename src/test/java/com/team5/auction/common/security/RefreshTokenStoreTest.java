package com.team5.auction.common.security;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.team5.auction.TestcontainersConfiguration;

/** 실제 Redis로 확인: 저장, 1회용 소비(GETDEL), 삭제, TTL, 원문 대신 해시 키 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class RefreshTokenStoreTest {

	@Autowired
	private RefreshTokenStore store;
	@Autowired
	private StringRedisTemplate redisTemplate;
	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@Test
	void 저장한_토큰은_한_번만_소비된다() {
		String token = newToken();
		store.save(token, 7L);

		assertThat(store.consume(token)).contains(7L);
		assertThat(store.consume(token)).isEmpty();
	}

	@Test
	void 삭제한_토큰은_소비할_수_없다() {
		String token = newToken();
		store.save(token, 7L);

		store.delete(token);

		assertThat(store.consume(token)).isEmpty();
	}

	@Test
	void 원문이_아닌_해시를_키로_쓰고_리프레시_만료시간만큼_TTL을_건다() {
		String token = newToken();
		store.save(token, 7L);

		assertThat(redisTemplate.keys("refresh:*"))
				.noneMatch(key -> key.contains(token));
		String key = redisTemplate.keys("refresh:*").stream()
				.filter(k -> "7".equals(redisTemplate.opsForValue().get(k)))
				.findFirst().orElseThrow();
		assertThat(redisTemplate.getExpire(key))
				.isPositive()
				.isLessThanOrEqualTo(jwtTokenProvider.getRefreshSeconds());

		store.delete(token);
	}

	@Test
	void 비어_있는_토큰은_조회하지_않고_비어_있다() {
		assertThat(store.consume(null)).isEmpty();
		assertThat(store.consume(" ")).isEmpty();
		store.delete(null);
	}

	private String newToken() {
		return "token-" + UUID.randomUUID();
	}
}
