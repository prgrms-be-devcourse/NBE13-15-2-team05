package com.team5.auction.notification.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.team5.auction.common.entity.RefType;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.notification.domain.Notification;
import com.team5.auction.notification.domain.NotificationType;
import com.team5.auction.notification.dto.NotificationResponse;
import com.team5.auction.notification.event.NotificationCreatedEvent;
import com.team5.auction.notification.exception.NotificationErrorCode;
import com.team5.auction.notification.repository.NotificationRepository;
import com.team5.auction.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/** 알림 서비스 (R-63) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {

	private final NotificationRepository notificationRepository;
	private final UserRepository userRepository;
	private final Clock clock;
	private final ApplicationEventPublisher eventPublisher;

	/**
	 * 알림 한 건 저장.
	 * 커밋 후 리스너에서 부르므로 원래 트랜잭션은 이미 끝났다. 새 트랜잭션을 열어야 저장된다 (계약서 6.2).
	 * 받는 사람은 이벤트에 id로만 오므로 조회 없이 참조만 건다.
	 * 저장한 알림은 이 트랜잭션이 커밋된 뒤 실시간 구독자에게도 보낸다 (NotificationStream).
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void send(Long userId, NotificationType type, String message, RefType refType, Long refId) {
		Notification notification = notificationRepository.save(
			Notification.create(userRepository.getReferenceById(userId), type, message, refType, refId));
		eventPublisher.publishEvent(new NotificationCreatedEvent(userId, NotificationResponse.from(notification)));
	}

	/** 내 알림 목록 */
	public Page<NotificationResponse> getMyNotifications(Long userId, Pageable pageable) {
		return notificationRepository.findByUserId(userId, pageable).map(NotificationResponse::from);
	}

	/** 읽음 처리. 남의 알림도 없는 알림과 같게 404로 응답한다 */
	@Transactional
	public void markRead(Long userId, Long notificationId) {
		Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
			.orElseThrow(() -> new BusinessException(NotificationErrorCode.NOTIFICATION_NOT_FOUND));
		notification.markRead(LocalDateTime.now(clock));
	}
}
