package com.team5.auction.bid.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.user.domain.User;

class AutoBidTest {

	@Test
	void 걸면_ACTIVE이고_최대_금액까지만_대신_입찰할_수_있다() {
		AutoBid autoBid = AutoBid.create(null, bidder(), 30_000);

		assertThat(autoBid.isActive()).isTrue();
		assertThat(autoBid.canBid(30_000)).isTrue();
		assertThat(autoBid.canBid(30_001)).isFalse();
		assertThat(autoBid.isOwnedBy(3L)).isTrue();
		assertThat(autoBid.isOwnedBy(4L)).isFalse();
	}

	@Test
	void 끝난_자동입찰은_대신_입찰하지_않는다() {
		AutoBid autoBid = AutoBid.create(null, bidder(), 30_000);

		autoBid.exhaust();

		assertThat(autoBid.getStatus()).isEqualTo(AutoBidStatus.EXHAUSTED);
		assertThat(autoBid.canBid(10_000)).isFalse();
	}

	@Test
	void 각_종료_메서드가_해당_상태로_바꾼다() {
		assertThat(finished(AutoBid::fail)).isEqualTo(AutoBidStatus.FAILED);
		assertThat(finished(AutoBid::cancel)).isEqualTo(AutoBidStatus.CANCELED);
		assertThat(finished(AutoBid::end)).isEqualTo(AutoBidStatus.ENDED);
	}

	@Test
	void 이미_끝난_자동입찰을_다시_끝내면_IllegalStateException() {
		AutoBid autoBid = AutoBid.create(null, bidder(), 30_000);
		autoBid.cancel();

		assertThatThrownBy(autoBid::end).isInstanceOf(IllegalStateException.class);
	}

	private AutoBidStatus finished(java.util.function.Consumer<AutoBid> action) {
		AutoBid autoBid = AutoBid.create(null, bidder(), 30_000);
		action.accept(autoBid);
		return autoBid.getStatus();
	}

	private User bidder() {
		User user = User.createUser("bidder@test.com", "encoded", "입찰자", "01000000000");
		ReflectionTestUtils.setField(user, "id", 3L);
		return user;
	}
}
