package com.team5.auction.notification.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.team5.auction.notification.domain.Notification;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

	/** 내 알림 목록. (user_id, id) 인덱스를 탄다 */
	Page<Notification> findByUserId(Long userId, Pageable pageable);

	/** 남의 알림은 없는 것과 같게 비어 있다 */
	Optional<Notification> findByIdAndUserId(Long id, Long userId);
}
