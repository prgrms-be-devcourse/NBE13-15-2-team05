package com.team5.auction.chat.event;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import com.team5.auction.chat.dto.ChatMessageResponse;
import com.team5.auction.chat.service.ChatService;
import com.team5.auction.common.stream.UserStreamSender;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.trade.event.TradeCreatedEvent;

/** ChatEventListener 단위 테스트. 리스너 메서드를 직접 호출해 커밋 뒤 동작만 확인한다 */
@ExtendWith(MockitoExtension.class)
class ChatEventListenerTest {

	private static final Long TRADE_ID = 10L;

	@Mock UserStreamSender userStreamSender;
	@Mock ChatService chatService;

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
		void 거래의_채팅방_생성을_요청한다() {
			// when
			listener.onTradeCreated(event);

			// then
			then(chatService).should().createRoom(TRADE_ID);
		}

		@Test
		void 방_생성이_실패해도_예외를_밖으로_던지지_않는다() {
			// given: 첫 전송과 겹쳐 trade_id unique 위반이 난 경우. 지연 생성이 메운다
			willThrow(new DataIntegrityViolationException("duplicate trade_id"))
				.given(chatService).createRoom(TRADE_ID);

			// when & then
			assertThatCode(() -> listener.onTradeCreated(event)).doesNotThrowAnyException();
		}
	}
}
