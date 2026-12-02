package com.team5.auction.notification.controller;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.team5.auction.common.entity.RefType;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.SecurityConfig;
import com.team5.auction.common.security.SecurityErrorHandler;
import com.team5.auction.notification.domain.NotificationType;
import com.team5.auction.notification.dto.NotificationResponse;
import com.team5.auction.notification.exception.NotificationErrorCode;
import com.team5.auction.notification.service.NotificationService;
import com.team5.auction.notification.stream.NotificationStream;
import com.team5.auction.user.domain.Role;

/** 알림 API: 토큰의 회원으로 조회·유형 필터·읽음 처리·전체 읽음·삭제·실시간 구독, 기본 정렬, 에러 응답 */
@WebMvcTest(NotificationController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, JwtTokenProvider.class})
@TestPropertySource(properties = {
	"jwt.secret=test-secret-key-must-be-at-least-32-bytes-long",
	"jwt.access-seconds=3600"
})
class NotificationControllerTest {

	private static final Long USER_ID = 7L;

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JwtTokenProvider jwtTokenProvider;
	@MockitoBean
	private NotificationService notificationService;
	@MockitoBean
	private NotificationStream notificationStream;

	@Test
	void 내_알림_목록을_최신순_20개로_조회한다() throws Exception {
		NotificationResponse item = new NotificationResponse(3L, NotificationType.OUTBID, "'맥북' 경매에 더 높은 입찰이 들어왔습니다.",
			RefType.AUCTION, 10L, false, LocalDateTime.of(2026, 11, 27, 12, 0));
		given(notificationService.getMyNotifications(eq(USER_ID), isNull(), any())).willReturn(new PageImpl<>(List.of(item)));

		mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[0].id").value(3))
			.andExpect(jsonPath("$.data.content[0].type").value("OUTBID"))
			.andExpect(jsonPath("$.data.content[0].refType").value("AUCTION"))
			.andExpect(jsonPath("$.data.content[0].refId").value(10))
			.andExpect(jsonPath("$.data.content[0].read").value(false))
			.andExpect(jsonPath("$.data.totalElements").value(1));

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		then(notificationService).should().getMyNotifications(eq(USER_ID), isNull(), pageable.capture());
		assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
		assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "id"));
	}

	@Test
	void 유형을_주면_그_유형으로_조회한다() throws Exception {
		given(notificationService.getMyNotifications(eq(USER_ID), eq(NotificationType.OUTBID), any()))
			.willReturn(new PageImpl<>(List.of()));

		mockMvc.perform(get("/api/notifications").param("type", "OUTBID").header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isOk());

		then(notificationService).should().getMyNotifications(eq(USER_ID), eq(NotificationType.OUTBID), any());
	}

	@Test
	void 없는_유형이면_400_INVALID_INPUT() throws Exception {
		mockMvc.perform(get("/api/notifications").param("type", "NOPE").header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

		then(notificationService).shouldHaveNoInteractions();
	}

	@Test
	void 전체_읽음은_바뀐_개수를_돌려준다() throws Exception {
		given(notificationService.markAllRead(USER_ID)).willReturn(3);

		mockMvc.perform(patch("/api/notifications/read-all").header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.updatedCount").value(3));
	}

	@Test
	void 삭제는_토큰의_회원으로_호출하고_204() throws Exception {
		mockMvc.perform(delete("/api/notifications/{id}", 3L).header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isNoContent());

		then(notificationService).should().delete(USER_ID, 3L);
	}

	@Test
	void 남의_알림이나_없는_알림을_삭제하면_404() throws Exception {
		willThrow(new BusinessException(NotificationErrorCode.NOTIFICATION_NOT_FOUND))
			.given(notificationService).delete(USER_ID, 99L);

		mockMvc.perform(delete("/api/notifications/{id}", 99L).header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("NOTIFICATION_NOT_FOUND"));
	}

	@Test
	void 토큰_없이_목록을_조회하면_401() throws Exception {
		mockMvc.perform(get("/api/notifications"))
			.andExpect(status().isUnauthorized());

		then(notificationService).shouldHaveNoInteractions();
	}

	@Test
	void 읽음_처리는_토큰의_회원으로_호출하고_200() throws Exception {
		mockMvc.perform(patch("/api/notifications/{id}/read", 3L).header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true));

		then(notificationService).should().markRead(USER_ID, 3L);
	}

	@Test
	void 남의_알림이나_없는_알림을_읽음_처리하면_404() throws Exception {
		willThrow(new BusinessException(NotificationErrorCode.NOTIFICATION_NOT_FOUND))
			.given(notificationService).markRead(USER_ID, 99L);

		mockMvc.perform(patch("/api/notifications/{id}/read", 99L).header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("NOTIFICATION_NOT_FOUND"));
	}

	@Test
	void 실시간_구독은_토큰의_회원으로_연결하고_연결이_끝날_때도_401이_나지_않는다() throws Exception {
		SseEmitter emitter = new SseEmitter();
		given(notificationStream.subscribe(USER_ID)).willReturn(emitter);

		MvcResult result = mockMvc.perform(get("/api/notifications/stream")
				.accept(MediaType.TEXT_EVENT_STREAM)
				.header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(request().asyncStarted())
			.andReturn();

		// 연결이 끝나면 스프링이 ASYNC 디스패치로 요청을 한 번 더 태운다. 이때 토큰 필터는 다시 돌지 않는다
		emitter.complete();

		mockMvc.perform(asyncDispatch(result))
			.andExpect(status().isOk());
	}

	@Test
	void 토큰_없이_실시간_구독하면_401() throws Exception {
		mockMvc.perform(get("/api/notifications/stream").accept(MediaType.TEXT_EVENT_STREAM))
			.andExpect(status().isUnauthorized());

		then(notificationStream).shouldHaveNoInteractions();
	}

	private String bearer() {
		return "Bearer " + jwtTokenProvider.createAccessToken(new LoginUser(USER_ID, Role.USER));
	}
}
