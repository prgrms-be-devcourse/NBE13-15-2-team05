package com.team5.auction.notification.stream;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.team5.auction.common.entity.RefType;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.stream.UserStreamSender;
import com.team5.auction.notification.controller.NotificationController;
import com.team5.auction.notification.domain.NotificationType;
import com.team5.auction.notification.dto.NotificationResponse;
import com.team5.auction.notification.event.NotificationCreatedEvent;
import com.team5.auction.notification.service.NotificationService;
import com.team5.auction.user.domain.Role;
import com.team5.auction.user.event.UserWithdrawnEvent;

/** 실시간 알림 구독(SSE): 연결 직후 connected, 내 알림만 전송, 탭 여러 개, 연결 정리, 다른 도메인 이벤트 전송, 탈퇴 시 종료 */
class NotificationStreamTest {

	private static final Long ME = 7L;
	private static final Long OTHER = 8L;

	private NotificationStream stream;
	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		stream = new NotificationStream();
		mockMvc = MockMvcBuilders
			.standaloneSetup(new NotificationController(mock(NotificationService.class), stream))
			.setCustomArgumentResolvers(new LoginUserResolver())
			.build();
	}

	@Test
	void 구독하면_connected_이벤트를_바로_보낸다() throws Exception {
		MvcResult result = subscribe(ME);

		assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
		assertThat(body(result)).contains("event:connected");
		assertThat(stream.subscriberCount(ME)).isEqualTo(1);
	}

	@Test
	void 내_알림이_저장되면_notification_이벤트로_보낸다() throws Exception {
		MvcResult result = subscribe(ME);

		stream.onNotificationCreated(new NotificationCreatedEvent(ME, outbid(3L)));

		assertThat(body(result))
			.contains("event:notification")
			.contains("\"id\":3")
			.contains("\"type\":\"OUTBID\"")
			.contains("\"refType\":\"AUCTION\"")
			.contains("\"read\":false");
	}

	@Test
	void 남의_알림은_보내지_않는다() throws Exception {
		MvcResult result = subscribe(ME);

		stream.onNotificationCreated(new NotificationCreatedEvent(OTHER, outbid(3L)));

		assertThat(body(result)).doesNotContain("event:notification");
	}

	@Test
	void 탭을_여러_개_열면_모든_연결로_보낸다() throws Exception {
		MvcResult first = subscribe(ME);
		MvcResult second = subscribe(ME);

		stream.onNotificationCreated(new NotificationCreatedEvent(ME, outbid(3L)));

		assertThat(stream.subscriberCount(ME)).isEqualTo(2);
		assertThat(body(first)).contains("event:notification");
		assertThat(body(second)).contains("event:notification");
	}

	@Test
	void 구독하지_않은_회원의_알림은_조용히_넘어간다() {
		assertThatCode(() -> stream.onNotificationCreated(new NotificationCreatedEvent(ME, outbid(3L))))
			.doesNotThrowAnyException();
	}

	@Test
	void 연결이_끝나면_구독_목록에서_빠진다() throws Exception {
		MvcResult result = subscribe(ME);

		result.getRequest().getAsyncContext().complete();

		assertThat(stream.subscriberCount(ME)).isZero();
	}

	@Test
	void 하트비트는_빈_신호를_보낸다() throws Exception {
		MvcResult result = subscribe(ME);

		stream.heartbeat();

		assertThat(body(result)).contains(":ping");
	}

	@Test
	void UserStreamSender로_보낸_이벤트는_받는_사람의_모든_연결로_간다() throws Exception {
		MvcResult first = subscribe(ME);
		MvcResult second = subscribe(ME);
		MvcResult other = subscribe(OTHER);

		UserStreamSender sender = stream;
		sender.send(ME, "chat", new ChatPayload(5L, "안녕하세요"));

		assertThat(body(first)).contains("event:chat").contains("\"content\":\"안녕하세요\"");
		assertThat(body(second)).contains("event:chat");
		assertThat(body(other)).doesNotContain("event:chat");
	}

	@Test
	void UserStreamSender는_연결이_없으면_조용히_넘어간다() {
		assertThatCode(() -> stream.send(ME, "chat", new ChatPayload(5L, "안녕하세요")))
			.doesNotThrowAnyException();
	}

	@Test
	void 탈퇴하면_그_회원의_연결을_모두_닫는다() throws Exception {
		MvcResult first = subscribe(ME);
		MvcResult second = subscribe(ME);
		subscribe(OTHER);

		stream.onUserWithdrawn(new UserWithdrawnEvent(ME));

		assertThat(stream.subscriberCount(ME)).isZero();
		assertThat(stream.subscriberCount(OTHER)).isEqualTo(1);
		assertThat(first.getAsyncResult()).isNull();
		assertThat(second.getAsyncResult()).isNull();
	}

	@Test
	void 연결이_없는_회원이_탈퇴해도_조용히_넘어간다() {
		assertThatCode(() -> stream.onUserWithdrawn(new UserWithdrawnEvent(ME))).doesNotThrowAnyException();
	}

	private record ChatPayload(Long id, String content) {
	}

	private MvcResult subscribe(Long userId) throws Exception {
		return mockMvc.perform(get("/api/notifications/stream")
				.accept(MediaType.TEXT_EVENT_STREAM)
				.requestAttr(LoginUserResolver.ATTR, new LoginUser(userId, Role.USER)))
			.andExpect(request().asyncStarted())
			.andReturn();
	}

	private static NotificationResponse outbid(Long id) {
		return new NotificationResponse(id, NotificationType.OUTBID, "'맥북' 경매에 더 높은 입찰이 들어왔습니다.",
			RefType.AUCTION, 10L, false, LocalDateTime.of(2026, 11, 30, 12, 0));
	}

	private String body(MvcResult result) throws Exception {
		return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
	}

	/** 시큐리티 없이 @AuthenticationPrincipal LoginUser를 요청 속성에서 꺼내 준다 */
	private static class LoginUserResolver implements HandlerMethodArgumentResolver {

		static final String ATTR = "loginUser";

		@Override
		public boolean supportsParameter(MethodParameter parameter) {
			return parameter.getParameterType().equals(LoginUser.class);
		}

		@Override
		public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
			NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
			return webRequest.getAttribute(ATTR, NativeWebRequest.SCOPE_REQUEST);
		}
	}
}
