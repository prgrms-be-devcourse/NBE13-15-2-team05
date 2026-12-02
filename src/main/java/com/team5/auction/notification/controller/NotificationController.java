package com.team5.auction.notification.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.team5.auction.common.response.ApiResponse;
import com.team5.auction.common.response.PageResponse;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.notification.domain.NotificationType;
import com.team5.auction.notification.dto.NotificationResponse;
import com.team5.auction.notification.dto.ReadAllResponse;
import com.team5.auction.notification.service.NotificationService;
import com.team5.auction.notification.stream.NotificationStream;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "알림")
@RestController
@RequiredArgsConstructor
public class NotificationController {

	private final NotificationService notificationService;
	private final NotificationStream notificationStream;

	@Operation(summary = "내 알림 목록", description = "최신순 (R-63). type을 주면 그 유형만 (R-133). 없는 유형이면 400 INVALID_INPUT")
	@GetMapping("/api/notifications")
	public ApiResponse<PageResponse<NotificationResponse>> getMyNotifications(
		@RequestParam(required = false) NotificationType type,
		@PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
		@AuthenticationPrincipal LoginUser loginUser
	) {
		return ApiResponse.ok(PageResponse.from(notificationService.getMyNotifications(loginUser.id(), type, pageable)));
	}

	@Operation(summary = "알림 전체 읽음", description = "안 읽은 내 알림을 모두 읽음 처리하고 바뀐 개수를 돌려줍니다 (R-133)")
	@PatchMapping("/api/notifications/read-all")
	public ApiResponse<ReadAllResponse> markAllRead(@AuthenticationPrincipal LoginUser loginUser) {
		return ApiResponse.ok(new ReadAllResponse(notificationService.markAllRead(loginUser.id())));
	}

	@Operation(summary = "알림 삭제", description = "실제로 지웁니다 (R-133). 남의 알림도 404 NOTIFICATION_NOT_FOUND")
	@DeleteMapping("/api/notifications/{notificationId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(
		@PathVariable Long notificationId,
		@AuthenticationPrincipal LoginUser loginUser
	) {
		notificationService.delete(loginUser.id(), notificationId);
	}

	@Operation(summary = "알림 읽음 처리", description = "남의 알림도 404 NOTIFICATION_NOT_FOUND. 이미 읽은 알림은 그대로 200")
	@PatchMapping("/api/notifications/{notificationId}/read")
	public ApiResponse<Void> markRead(
		@PathVariable Long notificationId,
		@AuthenticationPrincipal LoginUser loginUser
	) {
		notificationService.markRead(loginUser.id(), notificationId);
		return ApiResponse.ok();
	}

	@Operation(summary = "실시간 알림 구독 (SSE)",
		description = "연결 직후 connected 이벤트를, 이후 내 알림이 저장될 때마다 notification 이벤트(알림 목록의 한 줄과 같은 형식)를 보냅니다. "
			+ "Authorization 헤더가 필요해서 브라우저 기본 EventSource 대신 헤더를 넣을 수 있는 fetch 기반 클라이언트를 씁니다. "
			+ "연결이 없던 동안의 알림은 알림 목록에서 봅니다")
	@GetMapping(value = "/api/notifications/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter subscribe(@AuthenticationPrincipal LoginUser loginUser) {
		return notificationStream.subscribe(loginUser.id());
	}
}
