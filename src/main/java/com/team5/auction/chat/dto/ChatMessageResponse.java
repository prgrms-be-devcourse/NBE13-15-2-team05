package com.team5.auction.chat.dto;


import com.team5.auction.chat.domain.ChatMessage;

import java.time.LocalDateTime;

public record ChatMessageResponse(
        Long id,
        Long senderId,
        boolean mine,
        String content,
        LocalDateTime sentAt
) {
    public static ChatMessageResponse of (ChatMessage message, Long viewerId) {
        Long senderId = message.getSender().getId();

        return new ChatMessageResponse(
                message.getId(),
                senderId,
                senderId.equals(viewerId),
                message.getContent(),
                message.getCreatedAt()  // 메시지가 저장된 시각 = 보낸 시각
        );
    }
}
