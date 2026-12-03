package com.team5.auction.bid.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.BeanUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.repository.AuctionRepository;
import com.team5.auction.bid.domain.AutoBid;
import com.team5.auction.bid.domain.AutoBidStatus;
import com.team5.auction.bid.domain.Bid;
import com.team5.auction.bid.dto.BidResultResponse;
import com.team5.auction.bid.event.AutoBidFailedEvent;
import com.team5.auction.bid.event.BidPlacedEvent;
import com.team5.auction.bid.event.OutbidEvent;
import com.team5.auction.bid.exception.BidErrorCode;
import com.team5.auction.bid.repository.AutoBidRepository;
import com.team5.auction.bid.repository.BidRepository;
import com.team5.auction.common.config.TimeConfig;
import com.team5.auction.common.entity.Address;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.point.service.PointService;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.trade.service.TradeService;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.domain.UserStatus;
import com.team5.auction.user.repository.UserRepository;

/**
 * 입찰 뒤 자동입찰의 대신 입찰 (R-104 ~ R-109, R-112, R-113, 계약서 9.3).
 * 입찰 단위는 1,000원 고정. bidder(3)가 들어온 입찰을 하고, prevBidder(2)가 처리 전 최고 입찰자다.
 */
@ExtendWith(MockitoExtension.class)
class BidServiceAutoBidTest {

	private static final Long AUCTION_ID = 10L;
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 12, 0);
	private static final LocalDateTime END_AT = NOW.plusDays(1);

	@Mock
	private BidRepository bidRepository;
	@Mock
	private AuctionRepository auctionRepository;
	@Mock
	private UserRepository userRepository;
	@Mock
	private PointService pointService;
	@Mock
	private TradeService tradeService;
	@Mock
	private ApplicationEventPublisher eventPublisher;
	@Mock
	private AutoBidRepository autoBidRepository;

	private BidService bidService;

	private final User seller = user(1L);
	private final User prevBidder = user(2L);
	private final User bidder = user(3L);
	private final User other = user(4L);

	@BeforeEach
	void setUp() {
		Clock clock = Clock.fixed(NOW.atZone(TimeConfig.ZONE).toInstant(), TimeConfig.ZONE);
		BidUnitPolicy unitPolicy = currentPrice -> 1_000;
		AutoBidProcessor processor = new AutoBidProcessor(autoBidRepository, bidRepository, unitPolicy, pointService,
			eventPublisher);
		bidService = new BidService(bidRepository, auctionRepository, userRepository, unitPolicy, pointService,
			tradeService, processor, clock, eventPublisher);
	}

	@Test
	void 밀린_사람의_자동입찰이_상대_금액_더하기_단위로_대신_입찰해_자리를_지킨다() {
		Auction auction = auction(12_000, prevBidder, null);
		AutoBid prevAuto = autoBid(1L, prevBidder, 20_000);
		givenBid(auction, prevAuto);
		givenPointsEnough();

		BidResultResponse result = bidService.placeBid(AUCTION_ID, bidder.getId(), 15_000);

		// 들어온 입찰은 그대로 성공하고, 같은 트랜잭션에서 16,000으로 대신 입찰한다 (R-104)
		then(pointService).should().lockForBid(AUCTION_ID, bidder.getId(), 15_000, prevBidder.getId(), 12_000);
		then(pointService).should().tryLockForBid(AUCTION_ID, prevBidder.getId(), 16_000, bidder.getId(), 15_000);
		then(bidRepository).should().save(argThat(bid -> bid.isAuto() && bid.getAmount() == 16_000
			&& bid.isBidBy(prevBidder.getId())));
		assertThat(auction.getHighestBidder()).isSameAs(prevBidder);
		assertThat(auction.getBidCount()).isEqualTo(3);
		assertThat(prevAuto.getStatus()).isEqualTo(AutoBidStatus.ACTIVE);
		// 들어온 입찰이 바로 밀리면 알림 없이 응답으로 알리고, 자리를 지킨 사람에게도 OUTBID는 없다 (R-112)
		assertThat(result.highest()).isFalse();
		assertThat(result.currentPrice()).isEqualTo(16_000);
		then(eventPublisher).should(never()).publishEvent(any(OutbidEvent.class));
		// 화면에는 대신 입찰까지 끝난 최종 현재가가 한 번 나간다
		then(eventPublisher).should().publishEvent(
			new BidPlacedEvent(AUCTION_ID, 16_000, 17_000, 3, END_AT, false, AuctionStatus.ACTIVE));
	}

	@Test
	void 대신_입찰은_최대_금액을_넘지_않는다() {
		Auction auction = auction(12_000, prevBidder, null);
		givenBid(auction, autoBid(1L, prevBidder, 16_500));
		givenPointsEnough();

		bidService.placeBid(AUCTION_ID, bidder.getId(), 16_000);

		then(pointService).should().tryLockForBid(AUCTION_ID, prevBidder.getId(), 16_500, bidder.getId(), 16_000);
		assertThat(auction.getCurrentPrice()).isEqualTo(16_500);
	}

	@Test
	void 상대_금액이_최대_금액과_같으면_상대가_이기고_자동입찰은_EXHAUSTED와_OUTBID() {
		Auction auction = auction(12_000, prevBidder, null);
		AutoBid prevAuto = autoBid(1L, prevBidder, 20_000);
		givenBid(auction, prevAuto);

		BidResultResponse result = bidService.placeBid(AUCTION_ID, bidder.getId(), 20_000);

		then(pointService).should(never()).tryLockForBid(anyLong(), anyLong(), anyLong(), any(), anyLong());
		assertThat(prevAuto.getStatus()).isEqualTo(AutoBidStatus.EXHAUSTED);
		assertThat(result.highest()).isTrue();
		// 더 대신 입찰할 수 없게 된 사람에게 OUTBID 1건 (R-109, R-112)
		then(eventPublisher).should().publishEvent(new OutbidEvent(AUCTION_ID, "빈티지 카메라", prevBidder.getId(), 20_000));
	}

	@Test
	void 자동입찰끼리는_한_번에_계산해_최대_금액이_큰_쪽이_작은_쪽_더하기_단위로_이긴다() {
		Auction auction = auction(12_000, prevBidder, null);
		AutoBid strong = autoBid(2L, other, 30_000);
		AutoBid weak = autoBid(1L, prevBidder, 25_000);
		givenBid(auction, strong, weak);
		givenPointsEnough();

		bidService.placeBid(AUCTION_ID, bidder.getId(), 15_000);

		// 반복하지 않고 대신 입찰 한 번으로 끝난다 (R-105). 들어온 입찰 1건 + 대신 입찰 1건
		then(pointService).should().tryLockForBid(AUCTION_ID, other.getId(), 26_000, bidder.getId(), 15_000);
		then(bidRepository).should(times(2)).save(any(Bid.class));
		assertThat(auction.getHighestBidder()).isSameAs(other);
		assertThat(weak.getStatus()).isEqualTo(AutoBidStatus.EXHAUSTED);
		assertThat(strong.getStatus()).isEqualTo(AutoBidStatus.ACTIVE);
		// 처리 전 최고 입찰자가 최종적으로 밀렸으므로 OUTBID는 그 사람에게만 1건, 최종 현재가로 (R-112)
		then(eventPublisher).should().publishEvent(new OutbidEvent(AUCTION_ID, "빈티지 카메라", prevBidder.getId(), 26_000));
		then(eventPublisher).should(times(1)).publishEvent(any(OutbidEvent.class));
	}

	@Test
	void 자동입찰끼리_최대_금액이_같으면_먼저_건_쪽이_그_금액으로_이긴다() {
		Auction auction = auction(12_000, prevBidder, null);
		AutoBid first = autoBid(1L, prevBidder, 25_000);
		AutoBid second = autoBid(2L, other, 25_000);
		givenBid(auction, first, second);
		givenPointsEnough();

		bidService.placeBid(AUCTION_ID, bidder.getId(), 15_000);

		then(pointService).should().tryLockForBid(AUCTION_ID, prevBidder.getId(), 25_000, bidder.getId(), 15_000);
		assertThat(auction.getHighestBidder()).isSameAs(prevBidder);
		assertThat(second.getStatus()).isEqualTo(AutoBidStatus.EXHAUSTED);
	}

	@Test
	void 잔액이_모자라면_그_자동입찰만_FAILED이고_들어온_입찰은_성공한다() {
		Auction auction = auction(12_000, prevBidder, null);
		AutoBid prevAuto = autoBid(1L, prevBidder, 20_000);
		givenBid(auction, prevAuto);
		given(pointService.tryLockForBid(AUCTION_ID, prevBidder.getId(), 16_000, bidder.getId(), 15_000))
			.willReturn(false);

		BidResultResponse result = bidService.placeBid(AUCTION_ID, bidder.getId(), 15_000);

		assertThat(prevAuto.getStatus()).isEqualTo(AutoBidStatus.FAILED);
		assertThat(result.highest()).isTrue();
		assertThat(auction.getCurrentPrice()).isEqualTo(15_000);
		then(bidRepository).should(times(1)).save(any(Bid.class));
		// AUTO_BID_FAILED만 보내고 OUTBID는 따로 보내지 않는다 (R-108)
		then(eventPublisher).should().publishEvent(
			new AutoBidFailedEvent(AUCTION_ID, "빈티지 카메라", prevBidder.getId(), 20_000));
		then(eventPublisher).should(never()).publishEvent(any(OutbidEvent.class));
	}

	@Test
	void 이긴_자동입찰이_잔액_부족이면_다음_자동입찰로_다시_계산한다() {
		Auction auction = auction(12_000, prevBidder, null);
		AutoBid poor = autoBid(1L, prevBidder, 30_000);
		AutoBid next = autoBid(2L, other, 18_000);
		givenBid(auction, poor, next);
		// 처음 계산: poor가 18,000 + 1,000으로 이기려다 잔액 부족
		given(pointService.tryLockForBid(AUCTION_ID, prevBidder.getId(), 19_000, bidder.getId(), 15_000))
			.willReturn(false);
		// 다시 계산: 남은 next가 들어온 입찰 15,000 + 1,000으로 이긴다
		given(pointService.tryLockForBid(AUCTION_ID, other.getId(), 16_000, bidder.getId(), 15_000))
			.willReturn(true);

		bidService.placeBid(AUCTION_ID, bidder.getId(), 15_000);

		assertThat(poor.getStatus()).isEqualTo(AutoBidStatus.FAILED);
		assertThat(auction.getHighestBidder()).isSameAs(other);
		assertThat(auction.getCurrentPrice()).isEqualTo(16_000);
		// 처리 전 최고 입찰자(prevBidder)는 잔액 부족으로 밀렸으므로 AUTO_BID_FAILED만 (R-108)
		then(eventPublisher).should(never()).publishEvent(any(OutbidEvent.class));
	}

	@Test
	void 탈퇴한_회원의_자동입찰은_대신_입찰하지_않고_CANCELED() {
		Auction auction = auction(12_000, prevBidder, null);
		AutoBid prevAuto = autoBid(1L, withdrawn(prevBidder), 20_000);
		givenBid(auction, prevAuto);

		BidResultResponse result = bidService.placeBid(AUCTION_ID, bidder.getId(), 15_000);

		assertThat(prevAuto.getStatus()).isEqualTo(AutoBidStatus.CANCELED);
		assertThat(result.highest()).isTrue();
		then(pointService).should(never()).tryLockForBid(anyLong(), anyLong(), anyLong(), any(), anyLong());
	}

	@Test
	void 포인트를_묶는_사이_탈퇴가_커밋됐으면_BID_CONFLICT로_전체_롤백한다() {
		Auction auction = auction(12_000, prevBidder, null);
		givenBid(auction, autoBid(1L, prevBidder, 20_000));
		// tryLockForBid가 회원을 다시 읽었더니 탈퇴한 상태다
		given(pointService.tryLockForBid(AUCTION_ID, prevBidder.getId(), 16_000, bidder.getId(), 15_000))
			.willAnswer(invocation -> {
				withdrawn(prevBidder);
				return true;
			});

		assertThatThrownBy(() -> bidService.placeBid(AUCTION_ID, bidder.getId(), 15_000))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode")
			.isEqualTo(BidErrorCode.BID_CONFLICT);
		then(eventPublisher).should(never()).publishEvent(any(OutbidEvent.class));
	}

	@Test
	void 자동입찰을_걸며_한_입찰이_상대_최대_금액을_넘으면_상대_자동입찰은_EXHAUSTED() {
		// AutoBidService가 상대 최대 금액 20,000 + 1,000으로 바로 입찰한 경우다 (R-103, R-105)
		Auction auction = auction(12_000, prevBidder, null);
		AutoBid prevAuto = autoBid(1L, prevBidder, 20_000);
		AutoBid mine = autoBid(2L, bidder, 30_000);
		givenBid(auction, mine, prevAuto);

		BidResultResponse result = bidService.placeBid(AUCTION_ID, bidder.getId(), 21_000);

		then(pointService).should(never()).tryLockForBid(anyLong(), anyLong(), anyLong(), any(), anyLong());
		assertThat(result.highest()).isTrue();
		assertThat(prevAuto.getStatus()).isEqualTo(AutoBidStatus.EXHAUSTED);
		assertThat(mine.getStatus()).isEqualTo(AutoBidStatus.ACTIVE);
		then(eventPublisher).should().publishEvent(new OutbidEvent(AUCTION_ID, "빈티지 카메라", prevBidder.getId(), 21_000));
	}

	@Test
	void 자동입찰을_걸며_최소_입찰가로_들어갔는데_최대_금액이_같으면_먼저_건_상대가_이긴다() {
		Auction auction = auction(12_000, prevBidder, null);
		AutoBid prevAuto = autoBid(1L, prevBidder, 20_000);
		AutoBid mine = autoBid(2L, bidder, 20_000);
		givenBid(auction, prevAuto, mine);
		givenPointsEnough();

		BidResultResponse result = bidService.placeBid(AUCTION_ID, bidder.getId(), 13_000);

		then(pointService).should().tryLockForBid(AUCTION_ID, prevBidder.getId(), 20_000, bidder.getId(), 13_000);
		assertThat(result.highest()).isFalse();
		assertThat(mine.getStatus()).isEqualTo(AutoBidStatus.EXHAUSTED);
		assertThat(prevAuto.getStatus()).isEqualTo(AutoBidStatus.ACTIVE);
	}

	@Test
	void 대신_입찰도_마감_연장_대상이다() {
		Auction auction = auction(12_000, prevBidder, null);
		ReflectionTestUtils.setField(auction, "endAt", NOW.plusMinutes(10));
		givenBid(auction, autoBid(1L, prevBidder, 20_000));
		givenPointsEnough();

		BidResultResponse result = bidService.placeBid(AUCTION_ID, bidder.getId(), 15_000);

		// 들어온 입찰과 대신 입찰 모두 마감 직전이라 연장된다 (R-106)
		assertThat(result.extended()).isTrue();
		assertThat(result.endAt()).isEqualTo(NOW.plusMinutes(60));
	}

	@Test
	void 즉시구매로_끝나면_자동입찰을_계산하지_않는다() {
		Auction auction = auction(12_000, prevBidder, 50_000L);
		givenAuctionAndBidder(auction);
		givenSaveAssignsId();
		Trade trade = mock(Trade.class);
		given(trade.getId()).willReturn(900L);
		given(tradeService.createTrade(auction, bidder, TradeType.BUY_NOW, 50_000)).willReturn(trade);

		bidService.placeBid(AUCTION_ID, bidder.getId(), 50_000);

		then(autoBidRepository).shouldHaveNoInteractions();
		then(eventPublisher).should().publishEvent(new OutbidEvent(AUCTION_ID, "빈티지 카메라", prevBidder.getId(), 50_000));
	}

	private void givenBid(Auction auction, AutoBid... autoBids) {
		givenAuctionAndBidder(auction);
		givenSaveAssignsId();
		given(autoBidRepository.findByAuctionIdAndStatusOrderByMaxAmountDescIdAsc(AUCTION_ID, AutoBidStatus.ACTIVE))
			.willReturn(List.of(autoBids));
	}

	private void givenAuctionAndBidder(Auction auction) {
		given(auctionRepository.findById(AUCTION_ID)).willReturn(Optional.of(auction));
		given(userRepository.findById(bidder.getId())).willReturn(Optional.of(bidder));
	}

	private void givenSaveAssignsId() {
		given(bidRepository.save(any(Bid.class))).willAnswer(invocation -> {
			Bid bid = invocation.getArgument(0);
			ReflectionTestUtils.setField(bid, "id", 500L);
			return bid;
		});
	}

	private void givenPointsEnough() {
		given(pointService.tryLockForBid(anyLong(), anyLong(), anyLong(), any(), anyLong())).willReturn(true);
	}

	private Auction auction(long currentPrice, User highestBidder, Long buyNowPrice) {
		Auction auction = newEntity(Auction.class);
		ReflectionTestUtils.setField(auction, "id", AUCTION_ID);
		ReflectionTestUtils.setField(auction, "seller", seller);
		ReflectionTestUtils.setField(auction, "title", "빈티지 카메라");
		ReflectionTestUtils.setField(auction, "status", AuctionStatus.ACTIVE);
		ReflectionTestUtils.setField(auction, "startPrice", 10_000L);
		ReflectionTestUtils.setField(auction, "currentPrice", currentPrice);
		ReflectionTestUtils.setField(auction, "bidCount", 1);
		ReflectionTestUtils.setField(auction, "highestBidder", highestBidder);
		ReflectionTestUtils.setField(auction, "buyNowPrice", buyNowPrice);
		ReflectionTestUtils.setField(auction, "endAt", END_AT);
		ReflectionTestUtils.setField(auction, "originalEndAt", END_AT);
		ReflectionTestUtils.setField(auction, "extendEnabled", true);
		ReflectionTestUtils.setField(auction, "extendTriggerMinutes", 30);
		ReflectionTestUtils.setField(auction, "extendMinutes", 60);
		return auction;
	}

	private AutoBid autoBid(Long id, User owner, long maxAmount) {
		AutoBid autoBid = AutoBid.create(null, owner, maxAmount);
		ReflectionTestUtils.setField(autoBid, "id", id);
		return autoBid;
	}

	private static User user(Long id) {
		User user = newEntity(User.class);
		ReflectionTestUtils.setField(user, "id", id);
		ReflectionTestUtils.setField(user, "address", newEntity(Address.class));
		return user;
	}

	private static User withdrawn(User user) {
		ReflectionTestUtils.setField(user, "status", UserStatus.WITHDRAWN);
		return user;
	}

	private static <T> T newEntity(Class<T> type) {
		try {
			return BeanUtils.instantiateClass(type.getDeclaredConstructor());
		} catch (NoSuchMethodException e) {
			throw new IllegalStateException(e);
		}
	}
}
