package com.team5.auction.trade.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.common.config.AuctionPolicyProperties;
import com.team5.auction.common.entity.Address;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.point.service.Fee;
import com.team5.auction.point.service.FeeCalculator;
import com.team5.auction.point.service.PointService;
import com.team5.auction.trade.domain.CancelReason;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeRole;
import com.team5.auction.trade.domain.TradeStatus;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.trade.dto.AdminTradeResponse;
import com.team5.auction.trade.dto.TradeDetailResponse;
import com.team5.auction.trade.dto.TradeResponse;
import com.team5.auction.trade.dto.TradeStats;
import com.team5.auction.trade.event.TradeCanceledEvent;
import com.team5.auction.trade.event.TradeConfirmSoonEvent;
import com.team5.auction.trade.event.TradeCreatedEvent;
import com.team5.auction.trade.event.TradeShippedEvent;
import com.team5.auction.trade.exception.TradeErrorCode;
import com.team5.auction.trade.repository.TradeRepository;
import com.team5.auction.user.domain.User;

/** TradeServiceImpl 단위 테스트. DB 없이 Mockito로 돕니다. */
@ExtendWith(MockitoExtension.class)
class TradeServiceTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 25, 10, 0);
	private static final int SHIP_DEADLINE_DAYS = 3;
	private static final int AUTO_CONFIRM_DAYS = 7;

	@Mock FeeCalculator feeCalculator;
	@Mock PointService pointService;
	@Mock TradeRepository tradeRepository;
	@Mock ApplicationEventPublisher eventPublisher;
	@Mock Auction auction;
	@Mock User buyer;
	@Mock User seller;

	TradeServiceImpl tradeService;

	@BeforeEach
	void setUp() {
		Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
		AuctionPolicyProperties policy = new AuctionPolicyProperties(
			null, null, null,
			new AuctionPolicyProperties.TradePolicy(SHIP_DEADLINE_DAYS, AUTO_CONFIRM_DAYS),
			null);
		tradeService = new TradeServiceImpl(feeCalculator, clock, tradeRepository, eventPublisher, policy, pointService);
	}

	private final Pageable pageable = PageRequest.of(0, 20);

	/** 구매자(id=1), 판매자(id=2)가 있는 PAID 상태 거래. */
	private Trade participantTrade() {
		given(auction.getSeller()).willReturn(seller);
		// 구매자·판매자 중 한쪽만 확인하는 경우가 있어 lenient
		lenient().when(buyer.getId()).thenReturn(1L);
		lenient().when(seller.getId()).thenReturn(2L);
		Address address = new Address("홍길동", "010-1234-5678", "12345", "서울시", "101호");
		Fee fee = new Fee(new BigDecimal("0.05"), 2_500L, 47_500L);
		Trade trade = Trade.create(auction, buyer, TradeType.BID_WIN, 50_000L, fee, address, NOW, SHIP_DEADLINE_DAYS);
		ReflectionTestUtils.setField(trade, "id", 100L);
		given(tradeRepository.findById(100L)).willReturn(Optional.of(trade));
		return trade;
	}

	@Nested
	class createTrade {

		@Test
		void 거래를_PAID로_생성하고_이벤트를_발행한다() {
			// given
			Address buyerAddress = new Address("홍길동", "010-1234-5678", "12345", "서울시", "101호");
			Fee fee = new Fee(new BigDecimal("0.05"), 2_500L, 47_500L);

			given(buyer.hasAddress()).willReturn(true);
			given(buyer.getAddress()).willReturn(buyerAddress);
			given(buyer.getId()).willReturn(1L);
			given(seller.getId()).willReturn(2L);
			given(auction.getId()).willReturn(10L);
			given(auction.getTitle()).willReturn("테스트 경매");
			given(auction.getSeller()).willReturn(seller);
			given(feeCalculator.calculate(50_000L)).willReturn(fee);
			given(tradeRepository.save(any(Trade.class))).willAnswer(inv -> {
				Trade saved = inv.getArgument(0);
				ReflectionTestUtils.setField(saved, "id", 100L); // DB가 id를 채운 것처럼
				return saved;
			});

			// when
			Trade trade = tradeService.createTrade(auction, buyer, TradeType.BID_WIN, 50_000L);

			// then: 거래 필드
			assertThat(trade.getStatus()).isEqualTo(TradeStatus.PAID);
			assertThat(trade.getBuyer()).isSameAs(buyer);
			assertThat(trade.getSeller()).isSameAs(seller);
			assertThat(trade.getType()).isEqualTo(TradeType.BID_WIN);
			assertThat(trade.getPrice()).isEqualTo(50_000L);

			// 수수료 스냅샷 (R-54)
			assertThat(trade.getFeeRate()).isEqualByComparingTo("0.05");
			assertThat(trade.getFeeAmount()).isEqualTo(2_500L);
			assertThat(trade.getSettleAmount()).isEqualTo(47_500L);

			// 배송지는 복사본 (R-57)
			assertThat(trade.getShippingAddress()).isNotSameAs(buyerAddress);
			assertThat(trade.getShippingAddress()).usingRecursiveComparison().isEqualTo(buyerAddress);

			// 시각 (R-56)
			assertThat(trade.getTradedAt()).isEqualTo(NOW);
			assertThat(trade.getShipDeadlineAt()).isEqualTo(NOW.plusDays(SHIP_DEADLINE_DAYS));

			// then: 이벤트
			ArgumentCaptor<TradeCreatedEvent> captor = ArgumentCaptor.forClass(TradeCreatedEvent.class);
			then(eventPublisher).should().publishEvent(captor.capture());
			assertThat(captor.getValue()).isEqualTo(new TradeCreatedEvent(
				100L, 10L, "테스트 경매", 1L, 2L, TradeType.BID_WIN, 50_000L));
		}

		@Test
		void 구매자_배송지가_없으면_예외가_나고_저장하지_않는다() {
			// given
			given(buyer.hasAddress()).willReturn(false);
			given(buyer.getId()).willReturn(1L);

			// when & then
			assertThatThrownBy(() -> tradeService.createTrade(auction, buyer, TradeType.BUY_NOW, 50_000L))
				.isInstanceOf(IllegalStateException.class);

			then(tradeRepository).should(never()).save(any());
			then(eventPublisher).shouldHaveNoInteractions();
		}

		@Test
		void 거래_성립_후_구매자가_배송지를_바꿔도_거래_배송지는_그대로다() {
			// given: 실제 User로 배송지 변경을 재현
			User realBuyer = User.createUser("buyer@test.com", "password", "구매자", "010-1111-1111");
			ReflectionTestUtils.setField(realBuyer, "id", 1L);
			realBuyer.changeAddress(new Address("홍길동", "010-1234-5678", "12345", "서울시", "101호"));
			given(auction.getSeller()).willReturn(seller);
			given(feeCalculator.calculate(50_000L)).willReturn(new Fee(new BigDecimal("0.05"), 2_500L, 47_500L));
			given(tradeRepository.save(any(Trade.class))).willAnswer(inv -> inv.getArgument(0));

			Trade trade = tradeService.createTrade(auction, realBuyer, TradeType.BID_WIN, 50_000L);

			// when: 거래 성립 후 배송지 변경
			realBuyer.changeAddress(new Address("김철수", "010-9999-9999", "54321", "부산시", "202호"));

			// then: 거래 배송지는 성립 시점 그대로 (R-57)
			assertThat(trade.getShippingAddress().getRecipientName()).isEqualTo("홍길동");
			assertThat(trade.getShippingAddress().getAddress1()).isEqualTo("서울시");
		}
	}

	@Nested
	class getTrades {

		@Test
		void 구매자_상태없음이면_findByBuyerId() {
			given(tradeRepository.findByBuyerId(1L, pageable)).willReturn(Page.empty());

			tradeService.getTrades(1L, TradeRole.BUYER, null, pageable);

			then(tradeRepository).should().findByBuyerId(1L, pageable);
			then(tradeRepository).shouldHaveNoMoreInteractions();
		}

		@Test
		void 구매자_상태있음이면_findByBuyerIdAndStatus() {
			given(tradeRepository.findByBuyerIdAndStatus(1L, TradeStatus.PAID, pageable)).willReturn(Page.empty());

			tradeService.getTrades(1L, TradeRole.BUYER, TradeStatus.PAID, pageable);

			then(tradeRepository).should().findByBuyerIdAndStatus(1L, TradeStatus.PAID, pageable);
			then(tradeRepository).shouldHaveNoMoreInteractions();
		}

		@Test
		void 판매자_상태없음이면_findBySellerId() {
			given(tradeRepository.findBySellerId(2L, pageable)).willReturn(Page.empty());

			tradeService.getTrades(2L, TradeRole.SELLER, null, pageable);

			then(tradeRepository).should().findBySellerId(2L, pageable);
			then(tradeRepository).shouldHaveNoMoreInteractions();
		}

		@Test
		void 판매자_상태있음이면_findBySellerIdAndStatus() {
			given(tradeRepository.findBySellerIdAndStatus(2L, TradeStatus.SHIPPED, pageable)).willReturn(Page.empty());

			tradeService.getTrades(2L, TradeRole.SELLER, TradeStatus.SHIPPED, pageable);

			then(tradeRepository).should().findBySellerIdAndStatus(2L, TradeStatus.SHIPPED, pageable);
			then(tradeRepository).shouldHaveNoMoreInteractions();
		}

		@Test
		void 조회한_거래를_TradeResponse로_변환한다() {
			// given
			Trade trade = mock(Trade.class);
			given(auction.getId()).willReturn(10L);
			given(auction.getTitle()).willReturn("테스트 경매");
			given(trade.getId()).willReturn(100L);
			given(trade.getAuction()).willReturn(auction);
			given(trade.getType()).willReturn(TradeType.BUY_NOW);
			given(trade.getPrice()).willReturn(50_000L);
			given(trade.getStatus()).willReturn(TradeStatus.PAID);
			given(trade.getTradedAt()).willReturn(NOW);
			given(trade.getShipDeadlineAt()).willReturn(NOW.plusDays(SHIP_DEADLINE_DAYS));
			given(tradeRepository.findByBuyerId(1L, pageable))
				.willReturn(new PageImpl<>(List.of(trade), pageable, 1));

			// when
			Page<TradeResponse> result = tradeService.getTrades(1L, TradeRole.BUYER, null, pageable);

			// then
			assertThat(result.getTotalElements()).isEqualTo(1);
			assertThat(result.getContent().get(0)).isEqualTo(new TradeResponse(
				100L, 10L, "테스트 경매", TradeType.BUY_NOW, 50_000L, TradeStatus.PAID,
				NOW, NOW.plusDays(SHIP_DEADLINE_DAYS), null));
		}
	}

	@Nested
	class getTrade {

		@Test
		void 판매자가_조회하면_구매자_연락처와_수수료_정산금을_준다() {
			// given
			participantTrade();
			given(buyer.displayName()).willReturn("구매자");
			given(buyer.getPhone()).willReturn("010-1111-1111");

			// when
			TradeDetailResponse result = tradeService.getTrade(2L, 100L);

			// then: 상대방은 구매자 (R-50)
			assertThat(result.tradeId()).isEqualTo(100L);
			assertThat(result.counterpart())
				.isEqualTo(new TradeDetailResponse.Counterpart("구매자", "010-1111-1111"));
			// 수수료·정산금은 판매자에게 노출 (R-54)
			assertThat(result.feeAmount()).isEqualTo(2_500L);
			assertThat(result.settleAmount()).isEqualTo(47_500L);
		}

		@Test
		void 구매자가_조회하면_판매자_연락처를_주고_수수료_정산금은_숨긴다() {
			// given
			participantTrade();
			given(seller.displayName()).willReturn("판매자");
			given(seller.getPhone()).willReturn("010-2222-2222");

			// when
			TradeDetailResponse result = tradeService.getTrade(1L, 100L);

			// then: 상대방은 판매자 (R-50)
			assertThat(result.counterpart())
				.isEqualTo(new TradeDetailResponse.Counterpart("판매자", "010-2222-2222"));
			// 구매자에게는 수수료·정산금 숨김 (R-54)
			assertThat(result.feeAmount()).isNull();
			assertThat(result.settleAmount()).isNull();
		}

		@Test
		void 당사자가_아니면_TRADE_NOT_PARTICIPANT() {
			participantTrade();

			assertThatThrownBy(() -> tradeService.getTrade(3L, 100L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_PARTICIPANT);
		}

		@Test
		void 거래가_없으면_TRADE_NOT_FOUND() {
			given(tradeRepository.findById(999L)).willReturn(Optional.empty());

			assertThatThrownBy(() -> tradeService.getTrade(1L, 999L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_FOUND);
		}
	}

	@Nested
	class registerTracking {

		@Test
		void 판매자가_입력하면_SHIPPED로_바뀌고_이벤트를_발행한다() {
			// given
			Trade trade = participantTrade();
			given(auction.getTitle()).willReturn("테스트 경매");

			// when
			TradeDetailResponse result = tradeService.registerTracking(2L, 100L, "1234567890");

			// then: 상태·시각 (R-51, R-52)
			assertThat(trade.getStatus()).isEqualTo(TradeStatus.SHIPPED);
			assertThat(trade.getTrackingNumber()).isEqualTo("1234567890");
			assertThat(trade.getShippedAt()).isEqualTo(NOW);
			assertThat(trade.getAutoConfirmAt()).isEqualTo(NOW.plusDays(AUTO_CONFIRM_DAYS));
			// 판매자 기준 응답
			assertThat(result.feeAmount()).isEqualTo(2_500L);

			// then: 구매자에게 배송 알림 이벤트
			then(eventPublisher).should().publishEvent(
				new TradeShippedEvent(100L, "테스트 경매", 1L, "1234567890"));
		}

		@Test
		void 구매자가_입력하면_TRADE_NOT_PARTICIPANT() {
			Trade trade = participantTrade();

			assertThatThrownBy(() -> tradeService.registerTracking(1L, 100L, "1234567890"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_PARTICIPANT);

			assertThat(trade.getStatus()).isEqualTo(TradeStatus.PAID);
			then(eventPublisher).shouldHaveNoInteractions();
		}

		@Test
		void 이미_SHIPPED면_TRADE_INVALID_STATUS() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);

			assertThatThrownBy(() -> tradeService.registerTracking(2L, 100L, "1234567890"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_INVALID_STATUS);

			then(eventPublisher).shouldHaveNoInteractions();
		}

		@Test
		void 거래가_없으면_TRADE_NOT_FOUND() {
			given(tradeRepository.findById(999L)).willReturn(Optional.empty());

			assertThatThrownBy(() -> tradeService.registerTracking(2L, 999L, "1234567890"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_FOUND);
		}
	}

	@Nested
	class confirmTrade {

		@Test
		void 상태를_DB에_반영한_뒤에_포인트를_정산한다() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);

			tradeService.confirmTrade(1L, 100L);

			// flush에서 동시 수정 충돌을 먼저 잡아야 포인트가 잘못 움직이지 않음
			InOrder inOrder = inOrder(tradeRepository, pointService);
			inOrder.verify(tradeRepository).flush();
			inOrder.verify(pointService).confirmPurchase(100L, 1L, 50_000L, 2L, 47_500L);
		}

		@Test
		void 구매자가_확정하면_CONFIRMED로_바뀌고_포인트를_정산한다() {
			// given
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);

			// when
			TradeDetailResponse result = tradeService.confirmTrade(1L, 100L);

			// then: 상태·시각
			assertThat(trade.getStatus()).isEqualTo(TradeStatus.CONFIRMED);
			assertThat(trade.getConfirmedAt()).isEqualTo(NOW);
			// 구매자 포인트 차감, 판매자 정산 (R-53)
			then(pointService).should().confirmPurchase(100L, 1L, 50_000L, 2L, 47_500L);
			// 구매자 기준 응답이라 수수료·정산금 숨김
			assertThat(result.feeAmount()).isNull();
		}

		@Test
		void 판매자가_확정하면_TRADE_NOT_PARTICIPANT() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);

			assertThatThrownBy(() -> tradeService.confirmTrade(2L, 100L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_PARTICIPANT);

			assertThat(trade.getStatus()).isEqualTo(TradeStatus.SHIPPED);
			then(pointService).shouldHaveNoInteractions();
		}

		@Test
		void SHIPPED가_아니면_TRADE_INVALID_STATUS() {
			participantTrade(); // PAID 상태

			assertThatThrownBy(() -> tradeService.confirmTrade(1L, 100L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_INVALID_STATUS);

			then(pointService).shouldHaveNoInteractions();
		}

		@Test
		void 거래가_없으면_TRADE_NOT_FOUND() {
			given(tradeRepository.findById(999L)).willReturn(Optional.empty());

			assertThatThrownBy(() -> tradeService.confirmTrade(1L, 999L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_FOUND);
		}
	}

	@Nested
	class cancelTradeById {

		@Test
		void 상태를_DB에_반영한_뒤에_환불한다() {
			participantTrade();

			tradeService.cancelTradeById(99L, 100L);

			InOrder inOrder = inOrder(tradeRepository, pointService);
			inOrder.verify(tradeRepository).flush();
			inOrder.verify(pointService).refund(100L, 1L, 50_000L);
		}

		@Test
		void PAID면_취소하고_전액_환불하고_이벤트를_발행한다() {
			// given
			Trade trade = participantTrade();
			given(auction.getTitle()).willReturn("테스트 경매");

			// when
			tradeService.cancelTradeById(99L, 100L);

			// then: 상태·사유·시각
			assertThat(trade.getStatus()).isEqualTo(TradeStatus.CANCELED);
			assertThat(trade.getCancelReason()).isEqualTo(CancelReason.ADMIN);
			assertThat(trade.getCanceledAt()).isEqualTo(NOW);
			// 구매자에게 거래 금액 전액 환불 (R-55)
			then(pointService).should().refund(100L, 1L, 50_000L);
			// 구매자·판매자에게 취소 알림
			then(eventPublisher).should().publishEvent(
				new TradeCanceledEvent(100L, "테스트 경매", 1L, 2L, CancelReason.ADMIN));
		}

		@Test
		void SHIPPED도_취소할_수_있다() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);

			tradeService.cancelTradeById(99L, 100L);

			assertThat(trade.getStatus()).isEqualTo(TradeStatus.CANCELED);
			then(pointService).should().refund(100L, 1L, 50_000L);
		}

		@Test
		void CONFIRMED면_TRADE_INVALID_STATUS() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.CONFIRMED);

			assertThatThrownBy(() -> tradeService.cancelTradeById(99L, 100L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_INVALID_STATUS);

			then(pointService).shouldHaveNoInteractions();
			then(eventPublisher).shouldHaveNoInteractions();
		}

		@Test
		void 이미_CANCELED면_TRADE_INVALID_STATUS() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.CANCELED);

			assertThatThrownBy(() -> tradeService.cancelTradeById(99L, 100L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_INVALID_STATUS);

			then(pointService).shouldHaveNoInteractions();
		}

		@Test
		void 거래가_없으면_TRADE_NOT_FOUND() {
			given(tradeRepository.findById(999L)).willReturn(Optional.empty());

			assertThatThrownBy(() -> tradeService.cancelTradeById(99L, 999L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_NOT_FOUND);
		}
	}

	@Nested
	class cancelShipTimeout {

		@Test
		void 동시_수정_충돌이면_환불하지_않고_예외를_던진다() {
			participantTrade();
			willThrow(new OptimisticLockingFailureException("version 충돌")).given(tradeRepository).flush();

			assertThatThrownBy(() -> tradeService.cancelShipTimeout(100L))
				.isInstanceOf(OptimisticLockingFailureException.class);

			then(pointService).shouldHaveNoInteractions();
			then(eventPublisher).shouldHaveNoInteractions();
		}

		@Test
		void PAID면_SHIP_TIMEOUT으로_취소하고_환불만_한다() {
			// given
			Trade trade = participantTrade();
			given(auction.getTitle()).willReturn("테스트 경매");

			// when
			tradeService.cancelShipTimeout(100L);

			// then: 상태·사유·시각 (R-56)
			assertThat(trade.getStatus()).isEqualTo(TradeStatus.CANCELED);
			assertThat(trade.getCancelReason()).isEqualTo(CancelReason.SHIP_TIMEOUT);
			assertThat(trade.getCanceledAt()).isEqualTo(NOW);
			// 구매자 환불만, 판매자 불이익 없음 (R-56, R-58)
			then(pointService).should().refund(100L, 1L, 50_000L);
			then(pointService).shouldHaveNoMoreInteractions();
			then(eventPublisher).should().publishEvent(
				new TradeCanceledEvent(100L, "테스트 경매", 1L, 2L, CancelReason.SHIP_TIMEOUT));
		}

		@Test
		void 그사이_송장이_등록돼_SHIPPED면_취소하지_않는다() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);

			assertThatThrownBy(() -> tradeService.cancelShipTimeout(100L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_INVALID_STATUS);

			assertThat(trade.getStatus()).isEqualTo(TradeStatus.SHIPPED);
			then(pointService).shouldHaveNoInteractions();
			then(eventPublisher).shouldHaveNoInteractions();
		}
	}

	@Nested
	class autoConfirm {

		@Test
		void 동시_수정_충돌이면_정산하지_않고_예외를_던진다() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);
			willThrow(new OptimisticLockingFailureException("version 충돌")).given(tradeRepository).flush();

			assertThatThrownBy(() -> tradeService.autoConfirm(100L))
				.isInstanceOf(OptimisticLockingFailureException.class);

			then(pointService).shouldHaveNoInteractions();
		}

		@Test
		void SHIPPED면_CONFIRMED로_바꾸고_정산한다() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);

			tradeService.autoConfirm(100L);

			// 자동 구매확정 (R-52), 차감·정산 (R-53)
			assertThat(trade.getStatus()).isEqualTo(TradeStatus.CONFIRMED);
			assertThat(trade.getConfirmedAt()).isEqualTo(NOW);
			then(pointService).should().confirmPurchase(100L, 1L, 50_000L, 2L, 47_500L);
		}

		@Test
		void 그사이_구매자가_확정했으면_TRADE_INVALID_STATUS() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.CONFIRMED);

			assertThatThrownBy(() -> tradeService.autoConfirm(100L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(TradeErrorCode.TRADE_INVALID_STATUS);

			then(pointService).shouldHaveNoInteractions();
		}
	}

	@Nested
	class notifyConfirmSoon {

		@Test
		void SHIPPED이고_미발송이면_알림을_보내고_표시한다() {
			// given
			Trade trade = participantTrade();
			LocalDateTime autoConfirmAt = NOW.plusHours(12);
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);
			ReflectionTestUtils.setField(trade, "autoConfirmAt", autoConfirmAt);
			given(auction.getTitle()).willReturn("테스트 경매");

			// when
			tradeService.notifyConfirmSoon(100L);

			// then
			assertThat(trade.isConfirmSoonNotified()).isTrue();
			then(eventPublisher).should().publishEvent(
				new TradeConfirmSoonEvent(100L, "테스트 경매", 1L, autoConfirmAt));
		}

		@Test
		void 이미_보냈으면_다시_보내지_않는다() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);
			ReflectionTestUtils.setField(trade, "confirmSoonNotified", true);

			tradeService.notifyConfirmSoon(100L);

			then(eventPublisher).shouldHaveNoInteractions();
		}

		@Test
		void SHIPPED가_아니면_보내지_않는다() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.CONFIRMED);

			tradeService.notifyConfirmSoon(100L);

			assertThat(trade.isConfirmSoonNotified()).isFalse();
			then(eventPublisher).shouldHaveNoInteractions();
		}

		@Test
		void 두_번_호출해도_알림은_한_번만_간다() {
			Trade trade = participantTrade();
			ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);
			ReflectionTestUtils.setField(trade, "autoConfirmAt", NOW.plusHours(12));
			given(auction.getTitle()).willReturn("테스트 경매");

			tradeService.notifyConfirmSoon(100L);
			tradeService.notifyConfirmSoon(100L);

			then(eventPublisher).should(times(1)).publishEvent(any(TradeConfirmSoonEvent.class));
		}
	}

	@Nested
	class getAdminTrade {

		@Test
		void 상태로_조회한_거래를_운영자_응답으로_바꾼다() {
			// given
			given(auction.getSeller()).willReturn(seller);
			given(auction.getId()).willReturn(10L);
			given(auction.getTitle()).willReturn("테스트 경매");
			given(buyer.displayName()).willReturn("구매자");
			given(seller.displayName()).willReturn("판매자");
			Address address = new Address("홍길동", "010-1234-5678", "12345", "서울시", "101호");
			Fee fee = new Fee(new BigDecimal("0.05"), 2_500L, 47_500L);
			Trade trade = Trade.create(auction, buyer, TradeType.BID_WIN, 50_000L, fee, address, NOW, SHIP_DEADLINE_DAYS);
			ReflectionTestUtils.setField(trade, "id", 100L);
			given(tradeRepository.findByStatus(TradeStatus.PAID, pageable))
				.willReturn(new PageImpl<>(List.of(trade), pageable, 1));

			// when
			Page<AdminTradeResponse> result = tradeService.getAdminTrade(TradeStatus.PAID, pageable);

			// then
			assertThat(result.getContent()).containsExactly(new AdminTradeResponse(
				100L, 10L, "테스트 경매", "구매자", "판매자", 50_000L, TradeStatus.PAID, NOW));
		}

		@Test
		void 상태가_없으면_전체_상태를_조회한다() {
			given(tradeRepository.findAllBy(pageable)).willReturn(Page.empty(pageable));

			tradeService.getAdminTrade(null, pageable);

			then(tradeRepository).should().findAllBy(pageable);
			then(tradeRepository).should(never()).findByStatus(any(), any());
		}
	}

	@Nested
	class getStats {

		@Test
		void 기간별_집계를_모아_반환한다() {
			// 12/1 ~ 12/2 조회는 12/1 00:00 ~ 12/3 00:00으로 집계한다 (끝 날짜 포함)
			LocalDate from = LocalDate.of(2026, 12, 1);
			LocalDate to = LocalDate.of(2026, 12, 2);
			LocalDateTime start = LocalDateTime.of(2026, 12, 1, 0, 0);
			LocalDateTime end = LocalDateTime.of(2026, 12, 3, 0, 0);
			given(tradeRepository.countTradedBetween(start, end)).willReturn(3L);
			given(tradeRepository.sumPriceTradedBetween(start, end)).willReturn(150_000L);
			given(tradeRepository.sumFeeConfirmedBetween(start, end)).willReturn(5_000L);
			given(tradeRepository.countCanceledBetween(start, end)).willReturn(1L);

			TradeStats stats = tradeService.getStats(from, to);

			assertThat(stats).isEqualTo(new TradeStats(3L, 150_000L, 5_000L, 1L));
		}
	}

	@Nested
	class hasOngoingTradeAsSeller {

		@Test
		void PAID_SHIPPED_상태로_판매자_거래를_확인한다() {
			given(tradeRepository.existsBySeller_IdAndStatusIn(2L, List.of(TradeStatus.PAID, TradeStatus.SHIPPED)))
				.willReturn(true);

			assertThat(tradeService.hasOngoingTradeAsSeller(2L)).isTrue();
		}

		@Test
		void 진행_중인_거래가_없으면_false() {
			given(tradeRepository.existsBySeller_IdAndStatusIn(eq(2L), anyCollection())).willReturn(false);

			assertThat(tradeService.hasOngoingTradeAsSeller(2L)).isFalse();
		}
	}
}
