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

/** 알림 목록·읽음 처리·유형 필터·전체 읽음·삭제를 실제 DB로 확인: 내 알림만, 최신순, 남의 알림은 404 */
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

		Page<NotificationResponse> result = notificationService.getMyNotifications(me.getId(), null, LATEST);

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

		assertThat(notificationService.getMyNotifications(me.getId(), null, LATEST).getContent())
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

	@Test
	void 유형을_주면_그_유형의_내_알림만_보여준다() {
		notificationService.send(me.getId(), NotificationType.OUTBID, "밀림1", RefType.AUCTION, 10L);
		notificationService.send(me.getId(), NotificationType.AUCTION_WON, "낙찰", RefType.TRADE, 100L);
		notificationService.send(other.getId(), NotificationType.OUTBID, "남의 밀림", RefType.AUCTION, 10L);
		notificationService.send(me.getId(), NotificationType.OUTBID, "밀림2", RefType.AUCTION, 11L);

		Page<NotificationResponse> result = notificationService.getMyNotifications(me.getId(), NotificationType.OUTBID, LATEST);

		assertThat(result.getContent())
			.extracting(NotificationResponse::message)
			.containsExactly("밀림2", "밀림1");
		assertThat(result.getTotalElements()).isEqualTo(2);
	}

	@Test
	void 전체_읽음은_안_읽은_내_알림만_바꾸고_개수를_돌려준다() {
		Long alreadyRead = sendToMe();
		notificationService.markRead(me.getId(), alreadyRead);
		var firstReadAt = notificationRepository.findById(alreadyRead).map(Notification::getReadAt).orElseThrow();
		notificationService.send(me.getId(), NotificationType.OUTBID, "안 읽음1", RefType.AUCTION, 10L);
		notificationService.send(me.getId(), NotificationType.OUTBID, "안 읽음2", RefType.AUCTION, 10L);
		notificationService.send(other.getId(), NotificationType.OUTBID, "남의 알림", RefType.AUCTION, 10L);

		int updated = notificationService.markAllRead(me.getId());

		assertThat(updated).isEqualTo(2);
		assertThat(notificationService.getMyNotifications(me.getId(), null, LATEST).getContent())
			.allSatisfy(n -> assertThat(n.read()).isTrue());
		assertThat(notificationRepository.findById(alreadyRead).map(Notification::getReadAt)).contains(firstReadAt);
		assertThat(notificationService.getMyNotifications(other.getId(), null, LATEST).getContent())
			.singleElement()
			.satisfies(n -> assertThat(n.read()).isFalse());
	}

	@Test
	void 안_읽은_알림이_없으면_전체_읽음은_0() {
		assertThat(notificationService.markAllRead(me.getId())).isZero();
	}

	@Test
	void 내_알림을_삭제하면_실제로_지워진다() {
		Long id = sendToMe();

		notificationService.delete(me.getId(), id);

		assertThat(notificationRepository.findById(id)).isEmpty();
	}

	@Test
	void 남의_알림을_삭제하면_404_NOTIFICATION_NOT_FOUND이고_남아_있다() {
		Long id = sendToMe();

		assertThatThrownBy(() -> notificationService.delete(other.getId(), id))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode")
			.isEqualTo(NotificationErrorCode.NOTIFICATION_NOT_FOUND);
		assertThat(notificationRepository.findById(id)).isPresent();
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
