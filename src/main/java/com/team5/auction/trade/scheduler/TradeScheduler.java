package com.team5.auction.trade.scheduler;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeStatus;
import com.team5.auction.trade.repository.TradeRepository;
import com.team5.auction.trade.service.TradeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RequiredArgsConstructor
@Component
@Slf4j
public class TradeScheduler {

    private static final int CONFIRM_SOON_DAYS = 1;

    private final TradeService tradeService;
    private final TradeRepository tradeRepository;
    private final Clock clock;

    /** 송장 기한 지난 PAID 거래 자동 취소·환불 (R-56) */
    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.MINUTES)    // 10분
    public void cancelShipTimeoutTrades () {
        List<Trade> trades = tradeRepository.findByStatusAndShipDeadlineAtBefore(TradeStatus.PAID, LocalDateTime.now(clock));

        // 건별 트랜잭션, 한 건 실패해도 나머지는 계속 처리
        for (Trade trade : trades) {
            try {
                tradeService.cancelShipTimeout(trade.getId());
            } catch (BusinessException | OptimisticLockingFailureException e) {
                // 조회 후 상태가 바뀐 경우 (예: 그 사이 송장 등록)
                log.info("자동 취소 건너뜀. tradeId={}, msg={}", trade.getId(), e.getMessage());
            } catch (Exception e) {
                log.error("송장 기한 초과 자동 취소 실패. tradeId={}", trade.getId(), e);
            }
        }
    }

    /** autoConfirmAt 지난 SHIPPED 거래 자동 구매확정 (R-52) */
    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.MINUTES)    // 10분
    public void confirmAutoConfirmTrades() {
        List<Trade> trades = tradeRepository.findByStatusAndAutoConfirmAtBefore(TradeStatus.SHIPPED, LocalDateTime.now(clock));

        // 건별 트랜잭션, 한 건 실패해도 나머지는 계속 처리
        for (Trade trade : trades) {
            try {
                tradeService.autoConfirm(trade.getId());
            } catch (BusinessException | OptimisticLockingFailureException e) {
                // 조회 후 상태가 바뀐 경우 (예: 그 사이 수동 확정)
                log.info("자동 구매확정 건너뜀. tradeId={}, msg={}", trade.getId(), e.getMessage());
            } catch (Exception e) {
                log.error("자동 구매확정 실패. tradeId={}", trade.getId(), e);
            }
        }
    }

    /** 자동 확정 CONFIRM_SOON_DAYS일 전 구매자에게 임박 알림 (1회) */
    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)   // 1시간
    public void notifyConfirmSoonTrades() {
        // autoConfirmAt이 threshold 이전이면 확정 임박
        LocalDateTime threshold = LocalDateTime.now(clock).plusDays(CONFIRM_SOON_DAYS);

        List<Trade> trades = tradeRepository
                .findByStatusAndAutoConfirmAtBeforeAndConfirmSoonNotifiedFalse(TradeStatus.SHIPPED, threshold);

        for (Trade trade : trades) {
            try {
                tradeService.notifyConfirmSoon(trade.getId());
            } catch (Exception e) {
                log.error("구매확정 임박 알림 실패. tradeId={}", trade.getId(), e);
            }
        }
    }
}
