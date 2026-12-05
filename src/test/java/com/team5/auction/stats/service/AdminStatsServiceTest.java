package com.team5.auction.stats.service;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.stats.dto.AdminStatsResponse;
import com.team5.auction.stats.dto.DailyStatsResponse;
import com.team5.auction.stats.exception.StatsErrorCode;
import com.team5.auction.trade.dto.TradeStats;
import com.team5.auction.trade.service.TradeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

/** 운영자 통계 (C16, R-135). 거래 쪽 getStats는 목으로 두고, 기간 검증과 날짜별 값 조립을 확인한다 */
@ExtendWith(MockitoExtension.class)
class AdminStatsServiceTest {

    @Mock
    private TradeService tradeService;

    @InjectMocks
    private AdminStatsService adminStatsService;

    @Test
    void 기간_합계와_날짜별_값을_날짜순으로_돌려준다() {
        LocalDate day1 = LocalDate.of(2026, 12, 1);
        LocalDate day2 = LocalDate.of(2026, 12, 2);
        given(tradeService.getStats(day1, day2)).willReturn(TradeStats.of(3, 60_000, 1_500, 1));
        given(tradeService.getStats(day1, day1)).willReturn(TradeStats.of(1, 10_000, 500, 0));
        given(tradeService.getStats(day2, day2)).willReturn(TradeStats.of(2, 50_000, 1_000, 1));

        AdminStatsResponse result = adminStatsService.getStats(day1, day2);

        assertThat(result.tradeCount()).isEqualTo(3);
        assertThat(result.tradeAmount()).isEqualTo(60_000);
        assertThat(result.feeRevenue()).isEqualTo(1_500);
        assertThat(result.canceledCount()).isEqualTo(1);
        assertThat(result.daily()).containsExactly(
                new DailyStatsResponse(day1, 1, 10_000, 500),
                new DailyStatsResponse(day2, 2, 50_000, 1_000));
    }

    @Test
    void 시작일이_종료일보다_늦으면_거절한다() {
        assertThatThrownBy(() -> adminStatsService.getStats(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(StatsErrorCode.STATS_PERIOD_INVALID);
        then(tradeService).should(never()).getStats(any(), any());
    }

    @Test
    void 기간이_1년을_넘으면_거절한다() {
        LocalDate from = LocalDate.of(2025, 12, 1);

        assertThatThrownBy(() -> adminStatsService.getStats(from, from.plusYears(1).plusDays(1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(StatsErrorCode.STATS_PERIOD_INVALID);
        then(tradeService).should(never()).getStats(any(), any());
    }

    @Test
    void 종료일이_시작일로부터_딱_1년이면_허용한다() {
        LocalDate from = LocalDate.of(2025, 12, 1);
        given(tradeService.getStats(any(), any())).willReturn(TradeStats.of(0, 0, 0, 0));

        AdminStatsResponse result = adminStatsService.getStats(from, from.plusYears(1));

        assertThat(result.daily()).hasSize(366); // 2025-12-01 ~ 2026-12-01, 양 끝 포함
    }
}
