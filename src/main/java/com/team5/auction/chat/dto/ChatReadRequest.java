package com.team5.auction.chat.dto;

import jakarta.validation.constraints.NotNull;

/** 읽음 위치 갱신 요청. 이 id까지 읽은 것으로 저장하고, 더 앞의 id로는 되돌리지 않는다 (R-124) */
public record ChatReadRequest(
        /** 화면에서 마지막으로 본 메시지 id */
        @NotNull
        Long lastMessageId) {
}
