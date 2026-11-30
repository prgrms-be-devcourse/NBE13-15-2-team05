package com.team5.auction.notification.event;

import com.team5.auction.notification.dto.NotificationResponse;

/**
 * 알림 한 건이 저장됐다. NotificationStream이 커밋 후에 받아 받는 사람의 연결로 보낸다.
 * 알림 모듈 안에서만 쓰는 이벤트라 계약서의 도메인 이벤트 목록에는 넣지 않는다.
 */
public record NotificationCreatedEvent(Long userId, NotificationResponse notification) {
}
