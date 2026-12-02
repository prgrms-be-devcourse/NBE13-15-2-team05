package com.team5.auction.notification.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team5.auction.notification.domain.Notification;
import com.team5.auction.notification.domain.NotificationType;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

	/** 내 알림 목록. (user_id, id) 인덱스를 탄다 */
	Page<Notification> findByUserId(Long userId, Pageable pageable);

	/** 내 알림 중 한 유형만 (R-133). (user_id, id) 인덱스로 내 알림을 좁힌 뒤 유형을 거른다 */
	Page<Notification> findByUserIdAndType(Long userId, NotificationType type, Pageable pageable);

	/**
	 * 안 읽은 내 알림을 한 번에 읽음 처리한다 (R-133). 바뀐 개수를 돌려준다.
	 * 벌크 수정은 감사(updatedAt)를 거치지 않으므로 직접 넣는다.
	 * 영속성 컨텍스트에 남은 알림이 옛 값으로 보이지 않도록 끝나면 비운다
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
		update Notification n set n.readAt = :now, n.updatedAt = :now
		where n.user.id = :userId and n.readAt is null
		""")
	int markAllRead(@Param("userId") Long userId, @Param("now") LocalDateTime now);

	/** 남의 알림은 없는 것과 같게 비어 있다 */
	Optional<Notification> findByIdAndUserId(Long id, Long userId);
}
