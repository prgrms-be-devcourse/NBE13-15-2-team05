package com.team5.auction.chat.dto;

/** 길이 검증은 CHAT_MESSAGE_INVALID로 응답하려고 ChatMessage.create에서 합니다. (R-123) */
public record ChatMessageRequest(
        String content) {
}
