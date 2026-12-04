package com.team5.auction.stats.dto;

import java.time.LocalDate;

import com.team5.auction.trade.dto.TradeStats;

/** 하루치 통계 (C16). 문서대로 취소 건수는 넣지 않는다 */
public record DailyStatsResponse(LocalDate date, long tradeCount, long tradeAmount, long feeRevenue) {

    public static DailyStatsResponse of(LocalDate date, TradeStats stats) {
        return new DailyStatsResponse(date, stats.tradeCount(), stats.tradeAmount(), stats.feeRevenue());
    }
}