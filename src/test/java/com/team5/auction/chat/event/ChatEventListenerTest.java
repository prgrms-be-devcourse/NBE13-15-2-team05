package com.team5.auction.chat.event;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.team5.auction.chat.domain.ChatRoom;
import com.team5.auction.chat.dto.ChatMessageResponse;
import com.team5.auction.chat.repository.ChatRoomRepository;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.stream.UserStreamSender;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.trade.event.TradeCreatedEvent;
import com.team5.auction.trade.exception.TradeErrorCode;
import com.team5.auction.trade.repository.TradeRepository;

/** ChatEventListener 단위 테스트. 리스너 메서드를 직접 호출해 커밋 뒤 동작만 확인한다 */
@ExtendWith(MockitoExtension.class)
class ChatEventListenerTest {

	private static final Long TRADE_ID = 10L;

	@Mock UserStreamSender userStreamSender;
	@Mock TradeRepository tradeRepository;
	@Mock ChatRoomRepository chatRoomRepository;
	@Mock Trade trade;
	@Mock ChatRoom existingRoom;

	@InjectMocks ChatEventListener listener;

	@Nested
	class 메시지_실시간_전송 {

		@Test
		void 받는_사람에게_chat_이벤트로_보낸다() {
			// given
			ChatMessageResponse message = new ChatMessageResponse(
				100L, 1L, false, "송장 등록했어요", LocalDateTime.of(2026, 12, 4, 10, 0));

			// when
			listener.onChatMessageSent(new ChatMessageSentEvent(2L, message));

			// then
			then(userStreamSender).should().send(2L, "chat", message);
		}
	}

	@Nested
	class 거래_생성_시_채팅방_생성 {

		private final TradeCreatedEvent event =
			new TradeCreatedEvent(TRADE_ID, 5L, "아이폰 팝니다", 1L, 2L, TradeType.BID_WIN, 10_000L);

		@Test
		void 방이_없으면_거래의_채팅방을_만든다() {
			// given
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.empty());
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));

			// when
			listener.onTradeCreated(event);

			// then
			then(chatRoomRepository).should().save(argThat(room -> room.getTrade() == trade));
		}

		@Test
		void 지연_생성으로_방이_이미_있으면_만들지_않는다() {
			// given
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.of(existingRoom));

			// when
			listener.onTradeCreated(event);

			// then
			then(chatRoomRepository).should(never()).save(any());
			then(tradeRepository).shouldHaveNoInteractions();
		}

		@Test
		void 거래가_없으면_TRADE_NOT_FOUND이고_방을_만들지_않는다() {
			// given
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.empty());
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.empty());

			// when & then
			assertThatThrownBy(() -> listener.onTradeCreated(event))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_FOUND);
			then(chatRoomRepository).should(never()).save(any());
		}
	}
}
