package com.team5.auction.chat.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.chat.domain.ChatMessage;
import com.team5.auction.chat.domain.ChatRoom;
import com.team5.auction.chat.dto.ChatRoomResponse;
import com.team5.auction.chat.repository.ChatMessageRepository;
import com.team5.auction.chat.repository.ChatRoomRepository;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.user.domain.User;

/** ChatServiceImpl 단위 테스트. DB 없이 Mockito로 돕니다. */
@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

	private static final Long USER_ID = 1L;
	private static final Long TRADE_ID = 10L;
	private static final LocalDateTime SENT_AT = LocalDateTime.of(2026, 12, 3, 15, 12);

	@Mock ChatMessageRepository chatMessageRepository;
	@Mock ChatRoomRepository chatRoomRepository;
	@Mock ChatRoom room;
	@Mock Trade trade;
	@Mock Auction auction;
	@Mock User counterpart;
	@Mock ChatMessage lastMessage;

	@InjectMocks ChatServiceImpl chatService;

	@Nested
	class 내_채팅방_목록 {

		@BeforeEach
		void setUp() {
			// 방 하나: 거래 #10, 상대방 "판매자"
			given(chatRoomRepository.findAllByParticipant(USER_ID)).willReturn(List.of(room));
			given(room.getTrade()).willReturn(trade);
			given(trade.getId()).willReturn(TRADE_ID);
			given(trade.getAuction()).willReturn(auction);
			given(auction.getTitle()).willReturn("아이폰 팝니다");
			given(trade.getCounterpart(USER_ID)).willReturn(counterpart);
			given(counterpart.displayName()).willReturn("판매자");
		}

		@Test
		void 방마다_마지막_메시지와_안_읽은_수를_채운다() {
			// given
			given(chatMessageRepository.findTopByRoomOrderByIdDesc(room)).willReturn(Optional.of(lastMessage));
			given(lastMessage.getContent()).willReturn("송장 등록했어요");
			given(lastMessage.getCreatedAt()).willReturn(SENT_AT);
			given(room.lastReadMessageIdOf(USER_ID)).willReturn(10L);
			given(chatMessageRepository.countByRoomAndIdGreaterThanAndSender_IdNot(room, 10L, USER_ID)).willReturn(2L);
			given(room.isOpen()).willReturn(true);

			// when
			List<ChatRoomResponse> result = chatService.getChats(USER_ID);

			// then
			assertThat(result).containsExactly(new ChatRoomResponse(
				TRADE_ID, "아이폰 팝니다", "판매자", "송장 등록했어요", SENT_AT, 2L, true));
		}

		@Test
		void 읽은_적이_없으면_0_이후부터_전부_센다() {
			// given
			given(chatMessageRepository.findTopByRoomOrderByIdDesc(room)).willReturn(Optional.empty());
			given(room.lastReadMessageIdOf(USER_ID)).willReturn(null);
			given(chatMessageRepository.countByRoomAndIdGreaterThanAndSender_IdNot(room, 0L, USER_ID)).willReturn(3L);

			// when
			List<ChatRoomResponse> result = chatService.getChats(USER_ID);

			// then
			assertThat(result.get(0).unreadCount()).isEqualTo(3L);
		}

		@Test
		void 메시지가_없으면_미리보기는_null이다() {
			// given
			given(chatMessageRepository.findTopByRoomOrderByIdDesc(room)).willReturn(Optional.empty());

			// when
			ChatRoomResponse response = chatService.getChats(USER_ID).get(0);

			// then
			assertThat(response.lastMessage()).isNull();
			assertThat(response.lastMessageAt()).isNull();
		}

		@Test
		void 거래가_끝난_방은_보낼_수_없다() {
			// given
			given(chatMessageRepository.findTopByRoomOrderByIdDesc(room)).willReturn(Optional.empty());
			given(room.isOpen()).willReturn(false);

			// when
			ChatRoomResponse response = chatService.getChats(USER_ID).get(0);

			// then
			assertThat(response.writable()).isFalse();
		}
	}

	@Test
	void 참여한_방이_없으면_빈_목록이다() {
		// given
		given(chatRoomRepository.findAllByParticipant(USER_ID)).willReturn(List.of());

		// when & then
		assertThat(chatService.getChats(USER_ID)).isEmpty();
	}
}
