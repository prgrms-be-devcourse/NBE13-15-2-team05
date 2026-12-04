package com.team5.auction.stats.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.stats.dto.AdminStatsResponse;
import com.team5.auction.stats.dto.DailyStatsResponse;
import com.team5.auction.stats.exception.StatsErrorCode;
import com.team5.auction.trade.dto.TradeStats;
import com.team5.auction.trade.service.TradeService;

import lombok.RequiredArgsConstructor;

/**
 * 운영자 통계 (C16, R-135). 거래 데이터는 TradeService.getStats로만 받는다 (계약서 9.10).
 * readOnly 트랜잭션 하나 안에서 getStats를 여러 번 부른다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminStatsService {

    private final TradeService tradeService;

    /** from~to 기간(둘 다 포함)의 합계와 날짜별 값 */
    public AdminStatsResponse getStats(LocalDate from, LocalDate to) {
        validatePeriod(from, to);

        TradeStats total = tradeService.getStats(from, to);
        List<DailyStatsResponse> daily = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {  // from부터 to까지 하루씩
            daily.add(DailyStatsResponse.of(date, tradeService.getStats(date, date)));
        }
        return AdminStatsResponse.of(total, daily);
    }

    /** 시작일 ≤ 종료일, 최대 1년 (R-135). 기간 검증은 부르는 쪽이 한다 (계약서 9.10) */
    private void validatePeriod(LocalDate from, LocalDate to) {
        if (from.isAfter(to) || to.isAfter(from.plusYears(1))) {
            throw new BusinessException(StatsErrorCode.STATS_PERIOD_INVALID);
        }
    }
}
