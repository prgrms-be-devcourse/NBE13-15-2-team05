package com.team5.auction.notification.service;

import static org.assertj.core.api.Assertions.*;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.team5.auction.TestcontainersConfiguration;
import com.team5.auction.common.entity.RefType;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.notification.domain.Notification;
import com.team5.auction.notification.domain.NotificationType;
import com.team5.auction.notification.dto.NotificationResponse;
import com.team5.auction.notification.exception.NotificationErrorCode;
import com.team5.auction.notification.repository.NotificationRepository;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.repository.UserRepository;

/** 알림 목록·읽음 처리를 실제 DB로 확인: 내 알림만, 최신순, 남의 알림은 404 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class NotificationServiceTest {

	private static final PageRequest LATEST = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "id"));

	@Autowired
	private NotificationService notificationService;
	@Autowired
	private NotificationRepository notificationRepository;
	@Autowired
	private UserRepository userRepository;

	private User me;
	private User other;

	@BeforeEach
	void setUp() {
		me = userRepository.save(newUser());
		other = userRepository.save(newUser());
	}

	@AfterEach
	void tearDown() {
		notificationRepository.deleteAll(notificationRepository.findByUserId(me.getId(), LATEST));
		notificationRepository.deleteAll(notificationRepository.findByUserId(other.getId(), LATEST));
		userRepository.deleteAll(List.of(me, other));
	}

	@Test
	void 내_알림만_최신순으로_보여준다() {
		notificationService.send(me.getId(), NotificationType.OUTBID, "첫 번째", RefType.AUCTION, 10L);
		notificationService.send(other.getId(), NotificationType.OUTBID, "남의 알림", RefType.AUCTION, 10L);
		notificationService.send(me.getId(), NotificationType.AUCTION_WON, "두 번째", RefType.TRADE, 100L);

		Page<NotificationResponse> result = notificationService.getMyNotifications(me.getId(), LATEST);

		assertThat(result.getContent())
			.extracting(NotificationResponse::message)
			.containsExactly("두 번째", "첫 번째");
		assertThat(result.getContent()).allSatisfy(n -> {
			assertThat(n.read()).isFalse();
			assertThat(n.createdAt()).isNotNull();
		});
	}

	@Test
	void 읽음_처리하면_read가_true가_된다() {
		Long id = sendToMe();

		notificationService.markRead(me.getId(), id);

		assertThat(notificationService.getMyNotifications(me.getId(), LATEST).getContent())
			.singleElement()
			.satisfies(n -> assertThat(n.read()).isTrue());
	}

	@Test
	void 이미_읽은_알림을_다시_읽음_처리해도_처음_읽은_시각을_유지한다() {
		Long id = sendToMe();
		notificationService.markRead(me.getId(), id);
		var firstReadAt = notificationRepository.findById(id).map(Notification::getReadAt).orElseThrow();

		notificationService.markRead(me.getId(), id);

		assertThat(notificationRepository.findById(id).map(Notification::getReadAt)).contains(firstReadAt);
	}

	@Test
	void 남의_알림을_읽음_처리하면_404_NOTIFICATION_NOT_FOUND이고_읽음으로_바뀌지_않는다() {
		Long id = sendToMe();

		assertThatThrownBy(() -> notificationService.markRead(other.getId(), id))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode")
			.isEqualTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND);
		assertThat(notificationRepository.findById(id).map(Notification::isRead)).contains(false);
	}

	@Test
	void 없는_알림을_읽음_처리하면_404_NOTIFICATION_NOT_FOUND() {
		assertThatThrownBy(() -> notificationService.markRead(me.getId(), Long.MAX_VALUE))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode")
			.isEqualTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND);
	}

	private Long sendToMe() {
		notificationService.send(me.getId(), NotificationType.SHIPPED, "발송", RefType.TRADE, 100L);
		return notificationRepository.findByUserId(me.getId(), LATEST).getContent().getFirst().getId();
	}

	private static User newUser() {
		String key = UUID.randomUUID().toString().substring(0, 8);
		return User.createUser(key + "@test.com", "{noop}pw", "알림" + key, "010-0000-0000");
	}
}
