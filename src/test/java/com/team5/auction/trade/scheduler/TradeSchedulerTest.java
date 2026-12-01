package com.team5.auction.trade.scheduler;

import static org.mockito.BDDMockito.*;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeStatus;
import com.team5.auction.trade.exception.TradeErrorCode;
import com.team5.auction.trade.repository.TradeRepository;
import com.team5.auction.trade.service.TradeService;

/** TradeScheduler 단위 테스트. 조회 조건과 건별 예외 격리를 확인합니다. */
@ExtendWith(MockitoExtension.class)
class TradeSchedulerTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 25, 10, 0);

	@Mock TradeService tradeService;
	@Mock TradeRepository tradeRepository;

	TradeScheduler scheduler;

	@BeforeEach
	void setUp() {
		Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
		scheduler = new TradeScheduler(tradeService, tradeRepository, clock);
	}

	private Trade trade(Long id) {
		Trade trade = mock(Trade.class);
		given(trade.getId()).willReturn(id);
		return trade;
	}

	@Nested
	class cancelShipTimeoutTrades {

		@Test
		void 동시_수정_충돌이_나도_다음_거래를_계속_처리한다() {
			List<Trade> trades = List.of(trade(1L), trade(2L));
			given(tradeRepository.findByStatusAndShipDeadlineAtBefore(TradeStatus.PAID, NOW)).willReturn(trades);
			willThrow(new OptimisticLockingFailureException("version 충돌"))
				.given(tradeService).cancelShipTimeout(1L);

			scheduler.cancelShipTimeoutTrades();

			then(tradeService).should().cancelShipTimeout(2L);
		}

		@Test
		void 기한_지난_PAID_거래를_취소하고_한건_실패해도_계속한다() {
			// given: 1번은 그사이 송장이 등록돼 실패
			List<Trade> trades = List.of(trade(1L), trade(2L));
			given(tradeRepository.findByStatusAndShipDeadlineAtBefore(TradeStatus.PAID, NOW))
				.willReturn(trades);
			willThrow(new BusinessException(TradeErrorCode.TRADE_INVALID_STATUS))
				.given(tradeService).cancelShipTimeout(1L);

			// when
			scheduler.cancelShipTimeoutTrades();

			// then (R-56)
			then(tradeService).should().cancelShipTimeout(1L);
			then(tradeService).should().cancelShipTimeout(2L);
		}

		@Test
		void 대상이_없으면_서비스를_호출하지_않는다() {
			given(tradeRepository.findByStatusAndShipDeadlineAtBefore(TradeStatus.PAID, NOW)).willReturn(List.of());

			scheduler.cancelShipTimeoutTrades();

			then(tradeService).shouldHaveNoInteractions();
		}
	}

	@Nested
	class confirmAutoConfirmTrades {

		@Test
		void 동시_수정_충돌이_나도_다음_거래를_계속_처리한다() {
			List<Trade> trades = List.of(trade(1L), trade(2L));
			given(tradeRepository.findByStatusAndAutoConfirmAtBefore(TradeStatus.SHIPPED, NOW)).willReturn(trades);
			willThrow(new OptimisticLockingFailureException("version 충돌")).given(tradeService).autoConfirm(1L);

			scheduler.confirmAutoConfirmTrades();

			then(tradeService).should().autoConfirm(2L);
		}

		@Test
		void autoConfirmAt_지난_SHIPPED_거래를_확정하고_한건_실패해도_계속한다() {
			// given: 1번은 예상 못한 예외
			List<Trade> trades = List.of(trade(1L), trade(2L));
			given(tradeRepository.findByStatusAndAutoConfirmAtBefore(TradeStatus.SHIPPED, NOW))
				.willReturn(trades);
			willThrow(new RuntimeException("DB 오류")).given(tradeService).autoConfirm(1L);

			// when
			scheduler.confirmAutoConfirmTrades();

			// then (R-52)
			then(tradeService).should().autoConfirm(1L);
			then(tradeService).should().autoConfirm(2L);
		}
	}

	@Nested
	class notifyConfirmSoonTrades {

		@Test
		void 하루_안에_확정될_미발송_거래에_알림을_보낸다() {
			// given: 기준 시각 = now + 1일
			List<Trade> trades = List.of(trade(1L), trade(2L));
			given(tradeRepository.findByStatusAndAutoConfirmAtBeforeAndConfirmSoonNotifiedFalse(
				TradeStatus.SHIPPED, NOW.plusDays(1)))
				.willReturn(trades);
			willThrow(new RuntimeException("알림 오류")).given(tradeService).notifyConfirmSoon(1L);

			// when
			scheduler.notifyConfirmSoonTrades();

			// then
			then(tradeService).should().notifyConfirmSoon(1L);
			then(tradeService).should().notifyConfirmSoon(2L);
		}
	}
}
