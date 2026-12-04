package com.team5.auction.trade.dto;

public record TradeStats(
        long tradeCount,
        long tradeAmount,
        long feeRevenue,
        long canceledCount
) {
    public static TradeStats of (long tradeCount,long tradeAmount, long feeRevenue, long canceledCount) {
        return new TradeStats(tradeCount, tradeAmount, feeRevenue, canceledCount);
    }
}
