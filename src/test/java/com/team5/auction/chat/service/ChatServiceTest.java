package com.team5.auction.chat.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.chat.domain.ChatMessage;
import com.team5.auction.chat.domain.ChatRoom;
import com.team5.auction.chat.event.ChatMessageSentEvent;
import com.team5.auction.chat.dto.ChatMessageListResponse;
import com.team5.auction.chat.dto.ChatMessageResponse;
import com.team5.auction.chat.dto.ChatRoomResponse;
import com.team5.auction.chat.exception.ChatErrorCode;
import com.team5.auction.chat.repository.ChatMessageRepository;
import com.team5.auction.chat.repository.ChatRoomRepository;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.exception.TradeErrorCode;
import com.team5.auction.trade.repository.TradeRepository;
import com.team5.auction.user.domain.Role;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;

/** ChatServiceImpl 단위 테스트. DB 없이 Mockito로 돕니다. */
@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

	private static final Long USER_ID = 1L;
	private static final Long TRADE_ID = 10L;
	private static final LocalDateTime SENT_AT = LocalDateTime.of(2026, 12, 3, 15, 12);

	@Mock ChatMessageRepository chatMessageRepository;
	@Mock ChatRoomRepository chatRoomRepository;
	@Mock TradeRepository tradeRepository;
	@Mock ApplicationEventPublisher applicationEventPublisher;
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

	@Nested
	class 메시지_목록 {

		private static final Long OTHER_ID = 2L;

		/**
		 * id가 from부터 to까지 내림차순인 메시지 (레포지토리가 Desc로 돌려주는 모양)
		 * 확인용으로 더 가져온 1개는 응답에서 빠져 스텁이 안 쓰일 수 있어 lenient로 둔다
		 */
		private List<ChatMessage> messagesDesc(long from, long to) {
			User sender = mock(User.class);
			lenient().when(sender.getId()).thenReturn(OTHER_ID);
			return new ArrayList<>(LongStream.iterate(from, id -> id >= to, id -> id - 1)
				.mapToObj(id -> {
					ChatMessage message = mock(ChatMessage.class);
					lenient().when(message.getId()).thenReturn(id);
					lenient().when(message.getSender()).thenReturn(sender);
					return message;
				})
				.toList());
		}

		private List<Long> ids(ChatMessageListResponse response) {
			return response.messages().stream().map(ChatMessageResponse::id).toList();
		}

		@Test
		void before가_없으면_최신_size개를_오래된_순으로_준다() {
			// given: 최신 3개 + 확인용 1개 = 100~97
			List<ChatMessage> messages = messagesDesc(100, 97);
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(true);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.of(room));
			given(chatMessageRepository.findByRoomOrderByIdDesc(room, Limit.of(4))).willReturn(messages);

			// when
			ChatMessageListResponse result = chatService.getMessages(USER_ID, Role.USER, TRADE_ID, null, 3);

			// then
			assertThat(ids(result)).containsExactly(98L, 99L, 100L);
			assertThat(result.hasMore()).isTrue();
		}

		@Test
		void before가_있으면_그보다_이전_메시지를_준다() {
			// given
			List<ChatMessage> messages = messagesDesc(80, 77);
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(true);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.of(room));
			given(chatMessageRepository.findByRoomAndIdLessThanOrderByIdDesc(room, 81L, Limit.of(4)))
				.willReturn(messages);

			// when
			ChatMessageListResponse result = chatService.getMessages(USER_ID, Role.USER, TRADE_ID, 81L, 3);

			// then
			assertThat(ids(result)).containsExactly(78L, 79L, 80L);
			assertThat(result.hasMore()).isTrue();
		}

		@Test
		void 남은_메시지가_size_이하면_hasMore는_false다() {
			// given: 2개만 남음
			List<ChatMessage> messages = messagesDesc(2, 1);
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(true);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.of(room));
			given(chatMessageRepository.findByRoomAndIdLessThanOrderByIdDesc(room, 3L, Limit.of(4)))
				.willReturn(messages);

			// when
			ChatMessageListResponse result = chatService.getMessages(USER_ID, Role.USER, TRADE_ID, 3L, 3);

			// then
			assertThat(ids(result)).containsExactly(1L, 2L);
			assertThat(result.hasMore()).isFalse();
		}

		@Test
		void 내가_보낸_메시지인지_표시한다() {
			// given
			List<ChatMessage> messages = messagesDesc(1, 1);
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(OTHER_ID)).willReturn(true);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.of(room));
			given(chatMessageRepository.findByRoomOrderByIdDesc(room, Limit.of(4))).willReturn(messages);

			// when
			ChatMessageListResponse result = chatService.getMessages(OTHER_ID, Role.USER, TRADE_ID, null, 3);

			// then
			assertThat(result.messages().get(0).mine()).isTrue();
		}

		@Test
		void 운영자는_당사자가_아니어도_읽을_수_있다() {
			// given
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(false);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.of(room));
			given(chatMessageRepository.findByRoomOrderByIdDesc(room, Limit.of(4))).willReturn(new ArrayList<>());

			// when
			ChatMessageListResponse result = chatService.getMessages(USER_ID, Role.ADMIN, TRADE_ID, null, 3);

			// then
			assertThat(result.messages()).isEmpty();
			assertThat(result.hasMore()).isFalse();
		}

		@Test
		void 당사자가_아니면_CHAT_NOT_PARTICIPANT() {
			// given
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(false);

			// when & then
			assertThatThrownBy(() -> chatService.getMessages(USER_ID, Role.USER, TRADE_ID, null, 3))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ChatErrorCode.CHAT_NOT_PARTICIPANT);
		}

		@Test
		void 채팅방이_없으면_빈_목록을_주고_방은_만들지_않는다() {
			// given: 채팅 기능 전에 만들어진 거래라 방이 없다
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(true);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.empty());

			// when
			ChatMessageListResponse result = chatService.getMessages(USER_ID, Role.USER, TRADE_ID, null, 3);

			// then
			assertThat(result.messages()).isEmpty();
			assertThat(result.hasMore()).isFalse();
			then(chatRoomRepository).should(never()).save(any());
		}

		@Test
		void 거래가_없으면_TRADE_NOT_FOUND() {
			// given
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.empty());

			// when & then
			assertThatThrownBy(() -> chatService.getMessages(USER_ID, Role.USER, TRADE_ID, null, 3))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_FOUND);
		}
	}

	@Nested
	class 메시지_전송 {

		private static final Long COUNTERPART_ID = 2L;

		@Mock User sender;

		/** 구매자(USER_ID)가 진행 중인 거래 #10의 기존 방에 보내는 상황 */
		private void 구매자가_열린_방에_보낸다() {
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(true);
			given(trade.isBuyer(USER_ID)).willReturn(true);
			given(trade.getBuyer()).willReturn(sender);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.of(room));
			given(room.isOpen()).willReturn(true);
		}

		@Test
		void 당사자는_메시지를_보낼_수_있다() {
			// given
			구매자가_열린_방에_보낸다();
			given(sender.getId()).willReturn(USER_ID);
			given(chatMessageRepository.save(any(ChatMessage.class))).willAnswer(inv -> inv.getArgument(0));
			given(trade.getCounterpart(USER_ID)).willReturn(counterpart);
			given(counterpart.getId()).willReturn(COUNTERPART_ID);

			// when
			ChatMessageResponse result = chatService.sendMessage(USER_ID, TRADE_ID, "송장 등록했어요");

			// then
			assertThat(result.content()).isEqualTo("송장 등록했어요");
			assertThat(result.senderId()).isEqualTo(USER_ID);
			assertThat(result.mine()).isTrue();
			then(chatMessageRepository).should().save(any(ChatMessage.class));
		}

		@Test
		void 저장한_뒤_상대에게_보낼_이벤트를_발행한다() {
			// given
			구매자가_열린_방에_보낸다();
			given(sender.getId()).willReturn(USER_ID);
			given(chatMessageRepository.save(any(ChatMessage.class))).willAnswer(inv -> inv.getArgument(0));
			given(trade.getCounterpart(USER_ID)).willReturn(counterpart);
			given(counterpart.getId()).willReturn(COUNTERPART_ID);

			// when
			chatService.sendMessage(USER_ID, TRADE_ID, "송장 등록했어요");

			// then: 받는 사람은 상대방이고, 상대 화면 기준이라 mine은 false
			ArgumentCaptor<ChatMessageSentEvent> captor = ArgumentCaptor.forClass(ChatMessageSentEvent.class);
			then(applicationEventPublisher).should().publishEvent(captor.capture());
			ChatMessageSentEvent event = captor.getValue();
			assertThat(event.receiverId()).isEqualTo(COUNTERPART_ID);
			assertThat(event.message().content()).isEqualTo("송장 등록했어요");
			assertThat(event.message().mine()).isFalse();
		}

		@Test
		void 판매자가_보내면_보낸_사람은_판매자다() {
			// given
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(true);
			given(trade.isBuyer(USER_ID)).willReturn(false);
			given(trade.getSeller()).willReturn(sender);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.of(room));
			given(room.isOpen()).willReturn(true);
			given(sender.getId()).willReturn(USER_ID);
			given(chatMessageRepository.save(any(ChatMessage.class))).willAnswer(inv -> inv.getArgument(0));
			given(trade.getCounterpart(USER_ID)).willReturn(counterpart);
			given(counterpart.getId()).willReturn(COUNTERPART_ID);

			// when
			chatService.sendMessage(USER_ID, TRADE_ID, "안녕하세요");

			// then
			then(chatMessageRepository).should().save(argThat(message -> message.getSender() == sender));
		}

		@Test
		void 채팅방이_없으면_만들어서_보낸다() {
			// given
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(true);
			given(trade.isBuyer(USER_ID)).willReturn(true);
			given(trade.getBuyer()).willReturn(sender);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.empty());
			given(chatRoomRepository.save(any(ChatRoom.class))).willReturn(room);
			given(room.isOpen()).willReturn(true);
			given(sender.getId()).willReturn(USER_ID);
			given(chatMessageRepository.save(any(ChatMessage.class))).willAnswer(inv -> inv.getArgument(0));
			given(trade.getCounterpart(USER_ID)).willReturn(counterpart);
			given(counterpart.getId()).willReturn(COUNTERPART_ID);

			// when
			chatService.sendMessage(USER_ID, TRADE_ID, "안녕하세요");

			// then
			then(chatRoomRepository).should().save(any(ChatRoom.class));
		}

		@Test
		void 거래가_없으면_TRADE_NOT_FOUND() {
			// given
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.empty());

			// when & then
			assertThatThrownBy(() -> chatService.sendMessage(USER_ID, TRADE_ID, "안녕하세요"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_FOUND);
		}

		@Test
		void 당사자가_아니면_CHAT_NOT_PARTICIPANT() {
			// given
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(false);

			// when & then
			assertThatThrownBy(() -> chatService.sendMessage(USER_ID, TRADE_ID, "안녕하세요"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ChatErrorCode.CHAT_NOT_PARTICIPANT);
			then(chatMessageRepository).should(never()).save(any());
			then(applicationEventPublisher).should(never()).publishEvent(any());
		}

		@Test
		void 탈퇴_회원이면_USER_WITHDRAWN() {
			// given
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(true);
			given(trade.isBuyer(USER_ID)).willReturn(true);
			given(trade.getBuyer()).willReturn(sender);
			given(sender.isWithdrawn()).willReturn(true);

			// when & then
			assertThatThrownBy(() -> chatService.sendMessage(USER_ID, TRADE_ID, "안녕하세요"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(UserErrorCode.USER_WITHDRAWN);
			then(chatMessageRepository).should(never()).save(any());
			then(applicationEventPublisher).should(never()).publishEvent(any());
		}

		@Test
		void 끝난_거래면_CHAT_CLOSED() {
			// given
			구매자가_열린_방에_보낸다();
			given(room.isOpen()).willReturn(false);

			// when & then
			assertThatThrownBy(() -> chatService.sendMessage(USER_ID, TRADE_ID, "안녕하세요"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ChatErrorCode.CHAT_CLOSED);
			then(chatMessageRepository).should(never()).save(any());
			then(applicationEventPublisher).should(never()).publishEvent(any());
		}

		@Test
		void 빈_메시지면_CHAT_MESSAGE_INVALID() {
			// given
			구매자가_열린_방에_보낸다();

			// when & then
			assertThatThrownBy(() -> chatService.sendMessage(USER_ID, TRADE_ID, "  "))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ChatErrorCode.CHAT_MESSAGE_INVALID);
			then(chatMessageRepository).should(never()).save(any());
			then(applicationEventPublisher).should(never()).publishEvent(any());
		}
	}

	/** 거래 생성 이벤트에서 부른다. 실패 처리는 ChatEventListener가 한다 */
	@Nested
	class 채팅방_생성 {

		@Test
		void 방이_없으면_거래의_채팅방을_만든다() {
			// given
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.empty());
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));

			// when
			chatService.createRoom(TRADE_ID);

			// then
			then(chatRoomRepository).should().save(argThat(created -> created.getTrade() == trade));
		}

		@Test
		void 지연_생성으로_방이_이미_있으면_만들지_않는다() {
			// given
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.of(room));

			// when
			chatService.createRoom(TRADE_ID);

			// then
			then(chatRoomRepository).should(never()).save(any());
			then(tradeRepository).shouldHaveNoInteractions();
		}

		@Test
		void 거래가_없으면_TRADE_NOT_FOUND() {
			// given
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.empty());
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.empty());

			// when & then
			assertThatThrownBy(() -> chatService.createRoom(TRADE_ID))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_FOUND);
			then(chatRoomRepository).should(never()).save(any());
		}
	}

	/** 구매자·판매자 구분과 뒤로 되돌리지 않는 규칙은 ChatRoomTest에서 확인한다 */
	@Nested
	class 읽음_처리 {

		@Test
		void 당사자면_방의_읽음_위치를_갱신한다() {
			// given
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(true);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.of(room));

			// when
			chatService.markAsRead(USER_ID, TRADE_ID, 50L);

			// then
			then(room).should().markRead(USER_ID, 50L);
		}

		@Test
		void 채팅방이_없으면_아무것도_하지_않는다() {
			// given: 채팅 기능 전에 만들어진 거래라 방이 없다
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(true);
			given(chatRoomRepository.findByTrade_Id(TRADE_ID)).willReturn(Optional.empty());

			// when & then
			assertThatCode(() -> chatService.markAsRead(USER_ID, TRADE_ID, 50L)).doesNotThrowAnyException();
			then(chatRoomRepository).should(never()).save(any());
		}

		@Test
		void 당사자가_아니면_CHAT_NOT_PARTICIPANT() {
			// given: 운영자도 당사자가 아니면 읽음 위치를 바꿀 수 없다 (R-121)
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.of(trade));
			given(trade.isParticipant(USER_ID)).willReturn(false);

			// when & then
			assertThatThrownBy(() -> chatService.markAsRead(USER_ID, TRADE_ID, 50L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ChatErrorCode.CHAT_NOT_PARTICIPANT);
			then(room).should(never()).markRead(any(), any());
		}

		@Test
		void 거래가_없으면_TRADE_NOT_FOUND() {
			// given
			given(tradeRepository.findById(TRADE_ID)).willReturn(Optional.empty());

			// when & then
			assertThatThrownBy(() -> chatService.markAsRead(USER_ID, TRADE_ID, 50L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_FOUND);
			then(room).should(never()).markRead(any(), any());
		}
	}
}
