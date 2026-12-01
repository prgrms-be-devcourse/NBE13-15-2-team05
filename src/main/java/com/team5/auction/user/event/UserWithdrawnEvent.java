package com.team5.auction.user.event;

/** 회원 탈퇴 커밋 후 각 도메인이 정리하도록 알린다 (계약서 9.2). 자동입찰 취소, 알림 SSE 종료 */
public record UserWithdrawnEvent(Long userId) {
}
