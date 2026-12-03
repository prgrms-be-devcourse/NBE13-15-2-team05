package com.team5.auction.chat.dto;

import com.team5.auction.chat.domain.ChatMessage;

import java.time.LocalDateTime;
import java.util.List;

public record ChatMessageListResponse(
        List<ChatMessageResponse> messages,
        boolean hasMore
) {
    public static ChatMessageListResponse of (List<ChatMessage> messages, Long viewerId, boolean hasMore) {
        List<ChatMessageResponse> responses = messages.stream()
                .map(message -> ChatMessageResponse.of(message, viewerId))
                .toList();

        return new ChatMessageListResponse(responses, hasMore);
    }
}
