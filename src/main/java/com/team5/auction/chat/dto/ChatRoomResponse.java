package com.team5.auction.chat.dto;

import com.team5.auction.chat.domain.ChatMessage;
import com.team5.auction.trade.domain.Trade;

import java.time.LocalDateTime;

public record ChatRoomResponse(
        Long tradeId,
        String auctionTitle,
        String counterpartNickname,
        String lastMessage,
        LocalDateTime lastMessageAt,
        long unreadCount,
        boolean writable
) {
    public static ChatRoomResponse of (Trade trade, Long viewerId,
                                       ChatMessage lastMessage, long unreadCount, boolean writable) {

        return new ChatRoomResponse(
                trade.getId(),
                trade.getAuction().getTitle(),
                trade.getCounterpart(viewerId).displayName(),
                lastMessage != null ? lastMessage.getContent() : null,
                lastMessage != null ? lastMessage.getUpdatedAt() : null,
                unreadCount,
                writable
        );
    }
}
