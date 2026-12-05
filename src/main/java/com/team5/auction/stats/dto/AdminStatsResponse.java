package com.team5.auction.stats.dto;

import java.util.List;

import com.team5.auction.trade.dto.TradeStats;

/** 운영자 통계 응답 (C16, R-135). 기간 합계 + 날짜별 값 */
public record AdminStatsResponse(long tradeCount, long tradeAmount, long feeRevenue, long canceledCount,
                                 List<DailyStatsResponse> daily) {

    public static AdminStatsResponse of(TradeStats total, List<DailyStatsResponse> daily) {
        return new AdminStatsResponse(total.tradeCount(), total.tradeAmount(), total.feeRevenue(),
                total.canceledCount(), daily);
    }
}