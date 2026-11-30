package com.team5.auction.notification.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.team5.auction.common.response.ApiResponse;
import com.team5.auction.common.response.PageResponse;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.notification.dto.NotificationResponse;
import com.team5.auction.notification.service.NotificationService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "알림")
@RestController
@RequiredArgsConstructor
public class NotificationController {

	private final NotificationService notificationService;

	@Operation(summary = "내 알림 목록", description = "최신순 (R-63)")
	@GetMapping("/api/notifications")
	public ApiResponse<PageResponse<NotificationResponse>> getMyNotifications(
		@PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
		@AuthenticationPrincipal LoginUser loginUser
	) {
		return ApiResponse.ok(PageResponse.from(notificationService.getMyNotifications(loginUser.id(), pageable)));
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
}
