package com.team5.auction.notification.dto;

/** 전체 읽음 결과. 이번에 읽음으로 바뀐 알림 개수 (R-133) */
public record ReadAllResponse(int updatedCount) {
}
