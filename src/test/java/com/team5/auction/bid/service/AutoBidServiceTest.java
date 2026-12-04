package com.team5.auction.bid.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.bid.domain.AutoBid;
import com.team5.auction.bid.domain.AutoBidStatus;
import com.team5.auction.bid.dto.AutoBidResponse;
import com.team5.auction.bid.exception.BidErrorCode;
import com.team5.auction.bid.repository.AutoBidRepository;
import com.team5.auction.common.entity.Address;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.exception.ErrorCode;
import com.team5.auction.user.domain.User;

/** 자동입찰 걸기·조회·취소·정리 (R-100 ~ R-103, R-110, R-111, R-113). 입찰 단위는 1,000원 고정 */
@ExtendWith(MockitoExtension.class)
class AutoBidServiceTest {

	private static final Long AUCTION_ID = 10L;

	@Mock
	private AutoBidRepository autoBidRepository;

	private AutoBidService autoBidService;

	private final User me = user(3L);

	@BeforeEach
	void setUp() {
		autoBidService = new AutoBidService(autoBidRepository);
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

	private static void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
		assertThatThrownBy(call)
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode")
			.isEqualTo(code);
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
