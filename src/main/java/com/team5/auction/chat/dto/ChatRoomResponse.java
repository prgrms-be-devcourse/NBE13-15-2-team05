package com.team5.auction.chat.dto;

import com.team5.auction.chat.domain.ChatMessage;
import com.team5.auction.trade.domain.Trade;

import java.time.LocalDateTime;

/** 내 채팅방 목록의 한 줄. 채팅방은 거래 단위 1:1이라 tradeId로 방을 구분한다 (R-120) */
public record ChatRoomResponse(
        Long tradeId,
        String auctionTitle,
        /** 거래 상대방 닉네임. 내가 구매자면 판매자, 판매자면 구매자 */
        String counterpartNickname,
        /** 미리보기용 마지막 메시지. 대화가 없으면 null */
        String lastMessage,
        LocalDateTime lastMessageAt,
        /** 내가 마지막으로 읽은 이후 상대가 보낸 메시지 수 (R-124) */
        long unreadCount,
        /** 거래가 PAID·SHIPPED라 메시지를 보낼 수 있는지 (R-122) */
        boolean writable
) {
    /** viewerId는 상대방을 고르는 데 쓴다. lastMessage는 null이어도 된다 */
    public static ChatRoomResponse of (Trade trade, Long viewerId,
                                       ChatMessage lastMessage, long unreadCount, boolean writable) {

        return new ChatRoomResponse(
                trade.getId(),
                trade.getAuction().getTitle(),
                trade.getCounterpart(viewerId).displayName(),
                lastMessage != null ? lastMessage.getContent() : null,
                lastMessage != null ? lastMessage.getCreatedAt() : null,
                unreadCount,
                writable
        );
    }
}
