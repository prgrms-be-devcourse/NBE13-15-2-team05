package com.team5.auction.chat.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeStatus;
import com.team5.auction.user.domain.User;

class ChatRoomTest {

	private static final long BUYER = 1L;
	private static final long SELLER = 2L;
	private static final long OTHER = 3L;

	@Test
	void 구매자와_판매자만_당사자다() {
		ChatRoom room = ChatRoom.create(trade(TradeStatus.PAID));

		assertThat(room.isParticipant(BUYER)).isTrue();
		assertThat(room.isParticipant(SELLER)).isTrue();
		assertThat(room.isParticipant(OTHER)).isFalse();
		assertThat(room.isParticipant(null)).isFalse();
	}

	@Test
	void 결제완료_배송중일_때만_메시지를_보낼_수_있다() {
		assertThat(ChatRoom.create(trade(TradeStatus.PAID)).isOpen()).isTrue();
		assertThat(ChatRoom.create(trade(TradeStatus.SHIPPED)).isOpen()).isTrue();
		assertThat(ChatRoom.create(trade(TradeStatus.CONFIRMED)).isOpen()).isFalse();
		assertThat(ChatRoom.create(trade(TradeStatus.CANCELED)).isOpen()).isFalse();
	}

	@Test
	void 읽음_위치는_각자_따로_저장하고_뒤로_되돌리지_않는다() {
		ChatRoom room = ChatRoom.create(trade(TradeStatus.PAID));

		room.markRead(BUYER, 10L);
		room.markRead(BUYER, 5L);
		room.markRead(SELLER, 7L);
		room.markRead(OTHER, 99L);

		assertThat(room.lastReadMessageIdOf(BUYER)).isEqualTo(10L);
		assertThat(room.lastReadMessageIdOf(SELLER)).isEqualTo(7L);
		assertThat(room.lastReadMessageIdOf(OTHER)).isNull();
	}

	private Trade trade(TradeStatus status) {
		Trade trade = BeanUtils.instantiateClass(Trade.class);
		ReflectionTestUtils.setField(trade, "buyer", user(BUYER));
		ReflectionTestUtils.setField(trade, "seller", user(SELLER));
		ReflectionTestUtils.setField(trade, "status", status);
		return trade;
	}

	private User user(long id) {
		User user = User.createUser("u" + id + "@test.com", "encoded", "회원" + id, "01000000000");
		ReflectionTestUtils.setField(user, "id", id);
		return user;
	}
}
