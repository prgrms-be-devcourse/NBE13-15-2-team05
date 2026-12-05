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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.repository.AuctionRepository;
import com.team5.auction.bid.domain.AutoBid;
import com.team5.auction.bid.domain.AutoBidStatus;
import com.team5.auction.bid.dto.AutoBidResponse;
import com.team5.auction.bid.dto.BidResultResponse;
import com.team5.auction.bid.exception.BidErrorCode;
import com.team5.auction.bid.repository.AutoBidRepository;
import com.team5.auction.common.config.TimeConfig;
import com.team5.auction.common.entity.Address;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.exception.ErrorCode;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.domain.UserStatus;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.repository.UserRepository;

/** 자동입찰 걸기·조회·취소·정리 (R-100 ~ R-103, R-110, R-111, R-113). 입찰 단위는 1,000원 고정 */
@ExtendWith(MockitoExtension.class)
class AutoBidServiceTest {

	private static final Long AUCTION_ID = 10L;
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 12, 0);

	@Mock
	private AutoBidRepository autoBidRepository;
	@Mock
	private AuctionRepository auctionRepository;
	@Mock
	private UserRepository userRepository;
	@Mock
	private BidService bidService;

	private AutoBidService autoBidService;

	private final User seller = user(1L);
	private final User highest = user(2L);
	private final User me = user(3L);

	@BeforeEach
	void setUp() {
		Clock clock = Clock.fixed(NOW.atZone(TimeConfig.ZONE).toInstant(), TimeConfig.ZONE);
		autoBidService = new AutoBidService(autoBidRepository, auctionRepository, userRepository, bidService,
			currentPrice -> 1_000, clock);
	}

	@Test
	void 최고_입찰자가_아니면_걸면서_최소_입찰가로_바로_입찰한다() {
		Auction auction = auction(12_000, highest, null);
		givenRegister(auction, me);
		BidResultResponse bid = mock(BidResultResponse.class);
		given(bidService.placeBid(AUCTION_ID, me.getId(), 13_000)).willReturn(bid);

		AutoBidResponse result = autoBidService.register(AUCTION_ID, me.getId(), 30_000);

		then(autoBidRepository).should().save(argThat(autoBid -> autoBid.getMaxAmount() == 30_000
			&& autoBid.isOwnedBy(me.getId()) && autoBid.isActive()));
		assertThat(result.maxAmount()).isEqualTo(30_000);
		assertThat(result.status()).isEqualTo(AutoBidStatus.ACTIVE);
		assertThat(result.bid()).isSameAs(bid);
	}

	@Test
	void 최고_입찰자의_자동입찰보다_크면_그_최대_금액_더하기_단위로_바로_입찰한다() {
		Auction auction = auction(12_000, highest, null);
		givenRegister(auction, me);
		givenActive(autoBid(1L, highest, 20_000));

		autoBidService.register(AUCTION_ID, me.getId(), 30_000);

		// 최소 입찰가로 들어간 뒤 내 자동입찰이 다시 올린 것과 같은 결과다 (R-105)
		then(bidService).should().placeBid(AUCTION_ID, me.getId(), 21_000);
	}

	@Test
	void 최고_입찰자의_자동입찰보다_작거나_같으면_최소_입찰가로_들어간다() {
		Auction auction = auction(12_000, highest, null);
		givenRegister(auction, me);
		givenActive(autoBid(1L, highest, 20_000));

		autoBidService.register(AUCTION_ID, me.getId(), 20_000);

		// 내 최대 금액을 그대로 입찰하지 않는다. 공개 입찰 내역에 드러나지 않게 (R-110)
		then(bidService).should().placeBid(AUCTION_ID, me.getId(), 13_000);
	}

	@Test
	void 이미_최고_입찰자면_입찰하지_않고_걸어만_둔다() {
		Auction auction = auction(12_000, me, null);
		givenRegister(auction, me);

		AutoBidResponse result = autoBidService.register(AUCTION_ID, me.getId(), 30_000);

		then(bidService).shouldHaveNoInteractions();
		assertThat(result.bid()).isNull();
	}

	@ParameterizedTest
	@ValueSource(longs = {30_050, 12_000, 50_000, 60_000})
	void 최대_금액이_100원_단위가_아니거나_최소_입찰가_미만이거나_즉시구매가_이상이면_AUTO_BID_AMOUNT_INVALID(long maxAmount) {
		givenAuctionAndUser(auction(12_000, highest, 50_000L), me);

		assertError(() -> autoBidService.register(AUCTION_ID, me.getId(), maxAmount), BidErrorCode.AUTO_BID_AMOUNT_INVALID);
		then(autoBidRepository).should(never()).save(any());
	}

	@Test
	void 이미_ACTIVE_자동입찰이_있으면_AUTO_BID_ALREADY_EXISTS() {
		givenAuctionAndUser(auction(12_000, highest, null), me);
		given(autoBidRepository.existsByAuctionIdAndBidderIdAndStatus(AUCTION_ID, me.getId(), AutoBidStatus.ACTIVE))
			.willReturn(true);

		assertError(() -> autoBidService.register(AUCTION_ID, me.getId(), 30_000), BidErrorCode.AUTO_BID_ALREADY_EXISTS);
	}

	@Test
	void 마감된_경매면_AUCTION_CLOSED() {
		Auction auction = auction(12_000, highest, null);
		ReflectionTestUtils.setField(auction, "endAt", NOW);
		given(auctionRepository.findById(AUCTION_ID)).willReturn(Optional.of(auction));

		assertError(() -> autoBidService.register(AUCTION_ID, me.getId(), 30_000), BidErrorCode.AUCTION_CLOSED);
	}

	@Test
	void 판매자_본인이면_SELF_BID_NOT_ALLOWED() {
		givenAuctionAndUser(auction(12_000, highest, null), seller);

		assertError(() -> autoBidService.register(AUCTION_ID, seller.getId(), 30_000), BidErrorCode.SELF_BID_NOT_ALLOWED);
	}

	@Test
	void 배송지가_없으면_ADDRESS_REQUIRED() {
		ReflectionTestUtils.setField(me, "address", null);
		givenAuctionAndUser(auction(12_000, highest, null), me);

		assertError(() -> autoBidService.register(AUCTION_ID, me.getId(), 30_000), BidErrorCode.ADDRESS_REQUIRED);
	}

	@Test
	void 탈퇴한_회원이면_USER_WITHDRAWN() {
		ReflectionTestUtils.setField(me, "status", UserStatus.WITHDRAWN);
		givenAuctionAndUser(auction(12_000, highest, null), me);

		assertError(() -> autoBidService.register(AUCTION_ID, me.getId(), 30_000), UserErrorCode.USER_WITHDRAWN);
	}

	@Test
	void 조회는_가장_최근_것을_끝난_상태까지_보여준다() {
		AutoBid exhausted = autoBid(5L, me, 30_000);
		exhausted.exhaust();
		given(autoBidRepository.findFirstByAuctionIdAndBidderIdOrderByIdDesc(AUCTION_ID, me.getId()))
			.willReturn(Optional.of(exhausted));

		AutoBidResponse result = autoBidService.getLatest(AUCTION_ID, me.getId());

		assertThat(result.status()).isEqualTo(AutoBidStatus.EXHAUSTED);
		assertThat(result.bid()).isNull();
	}

	@Test
	void 건_적이_없으면_조회는_AUTO_BID_NOT_FOUND() {
		assertError(() -> autoBidService.getLatest(AUCTION_ID, me.getId()), BidErrorCode.AUTO_BID_NOT_FOUND);
	}

	@Test
	void 취소하면_CANCELED() {
		AutoBid active = autoBid(5L, me, 30_000);
		given(autoBidRepository.findFirstByAuctionIdAndBidderIdAndStatusOrderByIdDesc(AUCTION_ID, me.getId(),
			AutoBidStatus.ACTIVE)).willReturn(Optional.of(active));

		autoBidService.cancel(AUCTION_ID, me.getId());

		assertThat(active.getStatus()).isEqualTo(AutoBidStatus.CANCELED);
	}

	@Test
	void ACTIVE가_없으면_취소는_AUTO_BID_NOT_FOUND() {
		assertError(() -> autoBidService.cancel(AUCTION_ID, me.getId()), BidErrorCode.AUTO_BID_NOT_FOUND);
	}

	@Test
	void 경매가_끝나면_걸린_자동입찰은_모두_ENDED() {
		AutoBid a = autoBid(1L, highest, 20_000);
		AutoBid b = autoBid(2L, me, 30_000);
		givenActive(a, b);

		autoBidService.endAll(AUCTION_ID);

		assertThat(List.of(a.getStatus(), b.getStatus())).containsOnly(AutoBidStatus.ENDED);
	}

	@Test
	void 탈퇴하면_걸린_자동입찰은_모두_CANCELED() {
		AutoBid a = autoBid(1L, me, 20_000);
		given(autoBidRepository.findByBidderIdAndStatus(me.getId(), AutoBidStatus.ACTIVE)).willReturn(List.of(a));

		autoBidService.cancelAll(me.getId());

		assertThat(a.getStatus()).isEqualTo(AutoBidStatus.CANCELED);
	}

	private void givenRegister(Auction auction, User user) {
		givenAuctionAndUser(auction, user);
		given(autoBidRepository.save(any(AutoBid.class))).willAnswer(invocation -> {
			AutoBid autoBid = invocation.getArgument(0);
			ReflectionTestUtils.setField(autoBid, "id", 100L);
			return autoBid;
		});
	}

	private void givenAuctionAndUser(Auction auction, User user) {
		given(auctionRepository.findById(AUCTION_ID)).willReturn(Optional.of(auction));
		given(userRepository.findById(user.getId())).willReturn(Optional.of(user));
	}

	private void givenActive(AutoBid... autoBids) {
		given(autoBidRepository.findByAuctionIdAndStatusOrderByMaxAmountDescIdAsc(AUCTION_ID, AutoBidStatus.ACTIVE))
			.willReturn(List.of(autoBids));
	}

	private static void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
		assertThatThrownBy(call)
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode")
			.isEqualTo(code);
	}

	private Auction auction(long currentPrice, User highestBidder, Long buyNowPrice) {
		Auction auction = newEntity(Auction.class);
		ReflectionTestUtils.setField(auction, "id", AUCTION_ID);
		ReflectionTestUtils.setField(auction, "seller", seller);
		ReflectionTestUtils.setField(auction, "status", AuctionStatus.ACTIVE);
		ReflectionTestUtils.setField(auction, "startPrice", 10_000L);
		ReflectionTestUtils.setField(auction, "currentPrice", currentPrice);
		ReflectionTestUtils.setField(auction, "bidCount", 1);
		ReflectionTestUtils.setField(auction, "highestBidder", highestBidder);
		ReflectionTestUtils.setField(auction, "buyNowPrice", buyNowPrice);
		ReflectionTestUtils.setField(auction, "endAt", NOW.plusDays(1));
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

	private static <T> T newEntity(Class<T> type) {
		try {
			return BeanUtils.instantiateClass(type.getDeclaredConstructor());
		} catch (NoSuchMethodException e) {
			throw new IllegalStateException(e);
		}
	}
}
