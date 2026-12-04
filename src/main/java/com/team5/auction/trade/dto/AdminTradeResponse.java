package com.team5.auction.trade.dto;

import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeStatus;

import java.time.LocalDateTime;

public record AdminTradeResponse(
        Long tradeId,
        Long auctionId,
        String auctionTitle,
        String buyerNickname,
        String sellerNickname,
        Long price,
        TradeStatus status,
        LocalDateTime tradedAt
) {
    public static AdminTradeResponse from (Trade trade) {
        return new AdminTradeResponse(
                trade.getId(),
                trade.getAuction().getId(),
                trade.getAuction().getTitle(),
                trade.getBuyer().displayName(),
                trade.getSeller().displayName(),
                trade.getPrice(),
                trade.getStatus(),
                trade.getTradedAt()
        );
    }
}
