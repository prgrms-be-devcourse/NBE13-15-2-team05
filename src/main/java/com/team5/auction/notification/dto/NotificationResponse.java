package com.team5.auction.notification.dto;

import java.time.LocalDateTime;

import com.team5.auction.common.entity.RefType;
import com.team5.auction.notification.domain.Notification;
import com.team5.auction.notification.domain.NotificationType;

/**
 * 알림 한 줄.
 *
 * @param refType 눌렀을 때 이동할 대상 (경매 또는 거래)
 */
public record NotificationResponse(
	Long id,
	NotificationType type,
	String message,
	RefType refType,
	Long refId,
	boolean read,
	LocalDateTime createdAt
) {

	public static NotificationResponse from(Notification notification) {
		return new NotificationResponse(
			notification.getId(),
			notification.getType(),
			notification.getMessage(),
			notification.getRefType(),
			notification.getRefId(),
			notification.isRead(),
			notification.getCreatedAt());
	}
}
