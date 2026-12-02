package com.team5.auction.notification.stream;

/**
 * 회원의 실시간 연결(알림 스트림, {@code /api/notifications/stream})로 이벤트를 보낸다 (계약서 9.7).
 *
 * <p>채팅처럼 알림함에 저장하지 않는 실시간 전송에 쓴다. 별도 SSE 연결을 만들지 않고 알림 스트림을 같이 쓴다.
 * 탭이 여러 개면 모든 연결로 보내고, 연결이 없으면 아무것도 하지 않는다.
 * 전송 실패는 안에서 삼키므로 호출하는 쪽은 예외를 신경 쓰지 않아도 된다.
 *
 * <p>커밋 전에 부르면 롤백된 내용이 나갈 수 있으므로, 저장이 커밋된 뒤(AFTER_COMMIT)에 부른다.
 */
public interface UserStreamSender {

	/**
	 * @param userId    받는 회원
	 * @param eventName SSE 이벤트 이름 (예: "chat"). "connected", "notification"은 알림 스트림이 쓰므로 피한다
	 * @param data      JSON으로 바꿔 보낼 내용
	 */
	void send(Long userId, String eventName, Object data);
}
