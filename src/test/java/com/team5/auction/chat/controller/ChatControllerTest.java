package com.team5.auction.chat.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.team5.auction.chat.dto.ChatMessageListResponse;
import com.team5.auction.chat.dto.ChatMessageResponse;
import com.team5.auction.chat.dto.ChatRoomResponse;
import com.team5.auction.chat.exception.ChatErrorCode;
import com.team5.auction.chat.service.ChatService;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.SecurityConfig;
import com.team5.auction.common.security.SecurityErrorHandler;
import com.team5.auction.trade.exception.TradeErrorCode;
import com.team5.auction.user.domain.Role;
import com.team5.auction.user.exception.UserErrorCode;

/** ChatController 슬라이스 테스트. 실제 토큰으로 요청하고, 서비스는 목으로 둡니다. */
@WebMvcTest(ChatController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, JwtTokenProvider.class})
@TestPropertySource(properties = {
	"jwt.secret=test-secret-key-must-be-at-least-32-bytes-long",
	"jwt.access-seconds=3600"
})
class ChatControllerTest {

	private static final Long USER_ID = 7L;
	private static final Long TRADE_ID = 100L;
	private static final LocalDateTime SENT_AT = LocalDateTime.of(2026, 12, 4, 10, 0);

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private ChatService chatService;

	private String bearer(Role role) {
		return "Bearer " + jwtTokenProvider.createAccessToken(new LoginUser(USER_ID, role));
	}

	private String bearer() {
		return bearer(Role.USER);
	}

	private ChatMessageResponse message(Long id, boolean mine) {
		return new ChatMessageResponse(id, USER_ID, mine, "송장 등록했어요", SENT_AT);
	}

	@Nested
	class 내_채팅방_목록 {

		@Test
		void 방마다_안_읽은_개수를_준다() throws Exception {
			given(chatService.getChats(USER_ID)).willReturn(List.of(
				new ChatRoomResponse(TRADE_ID, "아이폰 팝니다", "판매자", "송장 등록했어요", SENT_AT, 3L, true)));

			mockMvc.perform(get("/api/chats").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data[0].tradeId").value(100))
				.andExpect(jsonPath("$.data[0].counterpartNickname").value("판매자"))
				.andExpect(jsonPath("$.data[0].unreadCount").value(3))
				.andExpect(jsonPath("$.data[0].writable").value(true));
		}

		@Test
		void 토큰이_없으면_401() throws Exception {
			mockMvc.perform(get("/api/chats"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		}
	}

	@Nested
	class 메시지_조회 {

		@Test
		void before와_size를_넘기고_오래된_순으로_준다() throws Exception {
			given(chatService.getMessages(USER_ID, Role.USER, TRADE_ID, 81L, 20)).willReturn(
				new ChatMessageListResponse(List.of(message(79L, true), message(80L, false)), true));

			mockMvc.perform(get("/api/trades/100/chat/messages").param("before", "81").param("size", "20")
					.header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.messages[0].id").value(79))
				.andExpect(jsonPath("$.data.messages[1].id").value(80))
				.andExpect(jsonPath("$.data.messages[0].mine").value(true))
				.andExpect(jsonPath("$.data.hasMore").value(true));
		}

		@Test
		void size를_안_주면_30이고_before는_null이다() throws Exception {
			given(chatService.getMessages(USER_ID, Role.USER, TRADE_ID, null, 30))
				.willReturn(new ChatMessageListResponse(List.of(), false));

			mockMvc.perform(get("/api/trades/100/chat/messages").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isOk());

			then(chatService).should().getMessages(USER_ID, Role.USER, TRADE_ID, null, 30);
		}

		@Test
		void 채팅방이_없는_기존_거래는_빈_목록이다() throws Exception {
			given(chatService.getMessages(USER_ID, Role.USER, TRADE_ID, null, 30))
				.willReturn(new ChatMessageListResponse(List.of(), false));

			mockMvc.perform(get("/api/trades/100/chat/messages").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.messages").isEmpty())
				.andExpect(jsonPath("$.data.hasMore").value(false));
		}

		@Test
		void 운영자는_role을_ADMIN으로_넘긴다() throws Exception {
			given(chatService.getMessages(USER_ID, Role.ADMIN, TRADE_ID, null, 30))
				.willReturn(new ChatMessageListResponse(List.of(), false));

			mockMvc.perform(get("/api/trades/100/chat/messages").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
				.andExpect(status().isOk());

			then(chatService).should().getMessages(USER_ID, Role.ADMIN, TRADE_ID, null, 30);
		}

		@Test
		void 당사자가_아니면_403_CHAT_NOT_PARTICIPANT() throws Exception {
			given(chatService.getMessages(USER_ID, Role.USER, TRADE_ID, null, 30))
				.willThrow(new BusinessException(ChatErrorCode.CHAT_NOT_PARTICIPANT));

			mockMvc.perform(get("/api/trades/100/chat/messages").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("CHAT_NOT_PARTICIPANT"));
		}

		@Test
		void 거래가_없으면_404_TRADE_NOT_FOUND() throws Exception {
			given(chatService.getMessages(USER_ID, Role.USER, 999L, null, 30))
				.willThrow(new BusinessException(TradeErrorCode.TRADE_NOT_FOUND));

			mockMvc.perform(get("/api/trades/999/chat/messages").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error.code").value("TRADE_NOT_FOUND"));
		}

		@Test
		void size가_0이면_400_INVALID_INPUT() throws Exception {
			mockMvc.perform(get("/api/trades/100/chat/messages").param("size", "0")
					.header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

			then(chatService).shouldHaveNoInteractions();
		}

		@Test
		void size가_100을_넘으면_400_INVALID_INPUT() throws Exception {
			mockMvc.perform(get("/api/trades/100/chat/messages").param("size", "101")
					.header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

			then(chatService).shouldHaveNoInteractions();
		}

		@Test
		void 토큰이_없으면_401() throws Exception {
			mockMvc.perform(get("/api/trades/100/chat/messages"))
				.andExpect(status().isUnauthorized());
		}
	}

	@Nested
	class 메시지_전송 {

		private ResultActions send(String json) throws Exception {
			return mockMvc.perform(post("/api/trades/100/chat/messages")
				.header(HttpHeaders.AUTHORIZATION, bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content(json));
		}

		@Test
		void 보내면_201과_메시지_한_건을_준다() throws Exception {
			given(chatService.sendMessage(USER_ID, TRADE_ID, "송장 등록했어요")).willReturn(message(101L, true));

			send("{\"content\":\"송장 등록했어요\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.id").value(101))
				.andExpect(jsonPath("$.data.content").value("송장 등록했어요"))
				.andExpect(jsonPath("$.data.mine").value(true));
		}

		@Test
		void 당사자가_아니면_403_CHAT_NOT_PARTICIPANT() throws Exception {
			given(chatService.sendMessage(USER_ID, TRADE_ID, "안녕하세요"))
				.willThrow(new BusinessException(ChatErrorCode.CHAT_NOT_PARTICIPANT));

			send("{\"content\":\"안녕하세요\"}")
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("CHAT_NOT_PARTICIPANT"));
		}

		@Test
		void 확정_취소된_거래면_409_CHAT_CLOSED() throws Exception {
			given(chatService.sendMessage(USER_ID, TRADE_ID, "안녕하세요"))
				.willThrow(new BusinessException(ChatErrorCode.CHAT_CLOSED));

			send("{\"content\":\"안녕하세요\"}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("CHAT_CLOSED"));
		}

		@Test
		void 빈_메시지면_400_CHAT_MESSAGE_INVALID() throws Exception {
			given(chatService.sendMessage(USER_ID, TRADE_ID, ""))
				.willThrow(new BusinessException(ChatErrorCode.CHAT_MESSAGE_INVALID));

			send("{\"content\":\"\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("CHAT_MESSAGE_INVALID"));
		}

		@Test
		void 탈퇴_회원이면_401_USER_WITHDRAWN() throws Exception {
			given(chatService.sendMessage(USER_ID, TRADE_ID, "안녕하세요"))
				.willThrow(new BusinessException(UserErrorCode.USER_WITHDRAWN));

			send("{\"content\":\"안녕하세요\"}")
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("USER_WITHDRAWN"));
		}

		@Test
		void 토큰이_없으면_401() throws Exception {
			mockMvc.perform(post("/api/trades/100/chat/messages")
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"content\":\"안녕하세요\"}"))
				.andExpect(status().isUnauthorized());

			then(chatService).shouldHaveNoInteractions();
		}
	}

	@Nested
	class 읽음_처리 {

		@Test
		void lastMessageId를_넘기고_204() throws Exception {
			mockMvc.perform(patch("/api/trades/100/chat/read")
					.header(HttpHeaders.AUTHORIZATION, bearer())
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"lastMessageId\":50}"))
				.andExpect(status().isNoContent());

			then(chatService).should().markAsRead(USER_ID, TRADE_ID, 50L);
		}

		@Test
		void lastMessageId가_없으면_400_INVALID_INPUT() throws Exception {
			mockMvc.perform(patch("/api/trades/100/chat/read")
					.header(HttpHeaders.AUTHORIZATION, bearer())
					.contentType(MediaType.APPLICATION_JSON)
					.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

			then(chatService).shouldHaveNoInteractions();
		}

		@Test
		void 당사자가_아니면_403_CHAT_NOT_PARTICIPANT() throws Exception {
			willThrow(new BusinessException(ChatErrorCode.CHAT_NOT_PARTICIPANT))
				.given(chatService).markAsRead(USER_ID, TRADE_ID, 50L);

			mockMvc.perform(patch("/api/trades/100/chat/read")
					.header(HttpHeaders.AUTHORIZATION, bearer())
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"lastMessageId\":50}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("CHAT_NOT_PARTICIPANT"));
		}
	}
}
