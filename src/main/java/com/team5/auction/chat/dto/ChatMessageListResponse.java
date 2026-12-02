package com.team5.auction.chat.dto;

import com.team5.auction.chat.domain.ChatMessage;

import java.time.LocalDateTime;
import java.util.List;

public record ChatMessageListResponse(
        List<ChatMessageResponse> messages,
        boolean hasMore
) {
    public static ChatMessageListResponse of (List<ChatMessage> messages, Long viewerId, boolean hasMore, LocalDateTime sentAt) {
        List<ChatMessageResponse> responses = messages.stream()
                .map(message -> ChatMessageResponse.of(message, viewerId, sentAt))
                .toList();

        return new ChatMessageListResponse(responses, hasMore);
    }
}
