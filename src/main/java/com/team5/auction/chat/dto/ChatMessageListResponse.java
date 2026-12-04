package com.team5.auction.chat.dto;

import com.team5.auction.chat.domain.ChatMessage;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 채팅 메시지 목록 응답. 이전 메시지는 id 커서(before)로 불러온다 (R-125)
 * hasMore가 true면 더 이전 메시지가 남아 있다
 */
public record ChatMessageListResponse(
        List<ChatMessageResponse> messages,
        boolean hasMore
) {
    /** 메시지 엔티티를 응답으로 바꾼다. viewerId는 내가 보낸 메시지인지 표시하는 데 쓴다 */
    public static ChatMessageListResponse of (List<ChatMessage> messages, Long viewerId, boolean hasMore) {
        List<ChatMessageResponse> responses = messages.stream()
                .map(message -> ChatMessageResponse.of(message, viewerId))
                .toList();

        return new ChatMessageListResponse(responses, hasMore);
    }
}
