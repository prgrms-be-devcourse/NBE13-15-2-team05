package com.team5.auction.user.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.common.entity.Address;

class UserWithdrawTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 2, 10, 0);

	@Test
	void 가입하면_ACTIVE이고_닉네임이_그대로_보인다() {
		User user = user();

		assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
		assertThat(user.isWithdrawn()).isFalse();
		assertThat(user.displayName()).isEqualTo("홍길동");
	}

	@Test
	void 탈퇴하면_상태가_바뀌고_개인정보를_익명화한다() {
		User user = user();
		user.changeAddress(new Address("홍길동", "01012345678", "12345", "서울시", "101호"));

		user.withdraw(NOW);

		assertThat(user.getStatus()).isEqualTo(UserStatus.WITHDRAWN);
		assertThat(user.getWithdrawnAt()).isEqualTo(NOW);
		assertThat(user.getEmail()).isEqualTo("withdrawn_7");
		assertThat(user.getNickname()).isEqualTo("withdrawn_7");
		assertThat(user.getPhone()).isNull();
		assertThat(user.hasAddress()).isFalse();
		assertThat(user.displayName()).isEqualTo(User.WITHDRAWN_DISPLAY_NAME);
	}

	@Test
	void 이미_탈퇴한_회원을_다시_탈퇴시키면_IllegalStateException() {
		User user = user();
		user.withdraw(NOW);

		assertThatThrownBy(() -> user.withdraw(NOW)).isInstanceOf(IllegalStateException.class);
	}

	private User user() {
		User user = User.createUser("hong@test.com", "encoded", "홍길동", "01012345678");
		ReflectionTestUtils.setField(user, "id", 7L);
		return user;
	}
}
