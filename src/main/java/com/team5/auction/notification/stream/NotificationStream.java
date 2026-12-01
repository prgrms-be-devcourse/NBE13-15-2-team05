package com.team5.auction.notification.stream;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.team5.auction.notification.event.NotificationCreatedEvent;

import lombok.extern.slf4j.Slf4j;

/**
 * 회원별 실시간 알림 구독(SSE) 관리.
 *
 * <p>알림이 저장돼 커밋되면 받는 사람의 연결로 바로 보낸다. 알림함 저장은 그대로이고, 이것은 그 위에 얹은 푸시다.
 * 연결이 없으면 보내지 않고, 사용자는 알림함에서 나중에 본다.
 * 한 회원이 탭을 여러 개 열 수 있으므로 회원마다 연결을 여러 개 둔다.
 * 연결은 서버 메모리에 들고 있으므로 서버가 한 대라는 전제다 (AuctionLiveStream과 같다).
 */
@Slf4j
@Component
public class NotificationStream {

	static final String CONNECTED = "connected";
	static final String NOTIFICATION = "notification";

	/** 시간이 지나면 끊고, 클라이언트가 다시 연결한다 */
	private static final long TIMEOUT_MILLIS = Duration.ofMinutes(30).toMillis();

	private final Map<Long, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();

	/**
	 * 구독을 시작한다. 연결 직후 connected 이벤트를 한 번 보낸다.
	 * 아무것도 보내지 않으면 응답 헤더가 나가지 않아 클라이언트가 연결됐는지 알 수 없다
	 */
	public SseEmitter subscribe(Long userId) {
		SseEmitter emitter = new SseEmitter(TIMEOUT_MILLIS);
		emitters.computeIfAbsent(userId, id -> ConcurrentHashMap.newKeySet()).add(emitter);
		emitter.onCompletion(() -> remove(userId, emitter));
		emitter.onTimeout(() -> remove(userId, emitter));
		emitter.onError(e -> remove(userId, emitter));

		send(userId, emitter, SseEmitter.event().name(CONNECTED).data("ok"));
		return emitter;
	}

	/**
	 * 알림 저장이 커밋된 뒤에 보낸다. 커밋 전에 보내면 롤백된 알림이 나갈 수 있다.
	 * 전송 실패는 여기서 모두 삼킨다. 알림은 이미 저장됐으므로 알림함에서 볼 수 있다
	 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void onNotificationCreated(NotificationCreatedEvent event) {
		Set<SseEmitter> targets = emitters.get(event.userId());
		if (targets == null) {
			return;
		}
		for (SseEmitter emitter : targets) {
			send(event.userId(), emitter, SseEmitter.event().name(NOTIFICATION).data(event.notification()));
		}
	}

	/** 조용한 연결을 프록시·브라우저가 끊지 않도록 주기적으로 빈 신호(주석)를 보낸다 */
	@Scheduled(fixedRate = 30_000)
	void heartbeat() {
		emitters.forEach((userId, targets) ->
			targets.forEach(emitter -> send(userId, emitter, SseEmitter.event().comment("ping"))));
	}

	int subscriberCount(Long userId) {
		Set<SseEmitter> targets = emitters.get(userId);
		return targets == null ? 0 : targets.size();
	}

	private void send(Long userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
		try {
			emitter.send(event);
		} catch (IOException | IllegalStateException e) {
			// 클라이언트가 이미 떠났거나 연결이 끝난 경우. 정리만 하고 넘어간다
			log.debug("알림 SSE 전송 실패. userId={}", userId, e);
			remove(userId, emitter);
		}
	}

	private void remove(Long userId, SseEmitter emitter) {
		emitters.computeIfPresent(userId, (id, targets) -> {
			targets.remove(emitter);
			return targets.isEmpty() ? null : targets;
		});
	}
}
