package com.team5.auction.chat.event;

import com.team5.auction.chat.dto.ChatMessageResponse;

public record ChatMessageSentEvent(
        Long receiverId,
        ChatMessageResponse message
) {
}
