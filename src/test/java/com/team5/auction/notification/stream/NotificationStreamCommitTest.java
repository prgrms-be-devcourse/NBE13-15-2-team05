package com.team5.auction.notification.stream;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import com.team5.auction.TestcontainersConfiguration;
import com.team5.auction.bid.event.OutbidEvent;
import com.team5.auction.notification.domain.Notification;
import com.team5.auction.notification.domain.NotificationType;
import com.team5.auction.notification.event.NotificationCreatedEvent;
import com.team5.auction.notification.repository.NotificationRepository;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.repository.UserRepository;

/**
 * 실제 트랜잭션으로 확인: 도메인 이벤트 → 알림 저장 → 저장 커밋 후 푸시.
 * 원래 요청이 롤백되거나 알림 저장이 실패하면 푸시하지 않는다
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class NotificationStreamCommitTest {

	@MockitoSpyBean
	private NotificationStream stream;
	@Autowired
	private ApplicationEventPublisher eventPublisher;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private NotificationRepository notificationRepository;
	@Autowired
	private UserRepository userRepository;

	private User user;

	@BeforeEach
	void setUp() {
		String key = UUID.randomUUID().toString().substring(0, 8);
		user = userRepository.save(User.createUser(key + "@test.com", "{noop}pw", "푸시" + key, "010-0000-0000"));
	}

	@AfterEach
	void tearDown() {
		notificationRepository.deleteAll(notificationsOf(user));
		userRepository.delete(user);
	}

	@Test
	void 원래_요청이_커밋되면_저장된_알림을_받는_사람에게_보낸다() {
		transactionTemplate.executeWithoutResult(status ->
			eventPublisher.publishEvent(new OutbidEvent(10L, "맥북 프로", user.getId(), 15_000)));

		ArgumentCaptor<NotificationCreatedEvent> captor = ArgumentCaptor.forClass(NotificationCreatedEvent.class);
		then(stream).should().onNotificationCreated(captor.capture());
		NotificationCreatedEvent pushed = captor.getValue();
		Notification saved = notificationsOf(user).getFirst();

		assertThat(pushed.userId()).isEqualTo(user.getId());
		assertThat(pushed.notification().id()).isEqualTo(saved.getId());
		assertThat(pushed.notification().type()).isEqualTo(NotificationType.OUTBID);
		assertThat(pushed.notification().createdAt()).isNotNull();
	}

	@Test
	void 원래_요청이_롤백되면_보내지_않는다() {
		transactionTemplate.executeWithoutResult(status -> {
			eventPublisher.publishEvent(new OutbidEvent(10L, "맥북 프로", user.getId(), 15_000));
			status.setRollbackOnly();
		});

		then(stream).should(never()).onNotificationCreated(any());
	}

	@Test
	void 알림_저장이_실패하면_보내지_않는다() {
		Long missingUserId = Long.MAX_VALUE; // 외래 키 위반으로 저장이 실패한다

		transactionTemplate.executeWithoutResult(status ->
			eventPublisher.publishEvent(new OutbidEvent(10L, "맥북 프로", missingUserId, 15_000)));

		then(stream).should(never()).onNotificationCreated(any());
	}

	private List<Notification> notificationsOf(User target) {
		return notificationRepository.findAll().stream()
			.filter(n -> n.getUser().getId().equals(target.getId()))
			.toList();
	}
}
