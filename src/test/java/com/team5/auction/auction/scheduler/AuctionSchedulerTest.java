package com.team5.auction.auction.scheduler;

import static org.mockito.BDDMockito.*;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.auction.service.AuctionService;
import com.team5.auction.common.exception.BusinessException;

/** AuctionScheduler 단위 테스트. 종료 대상을 한 건씩 처리하고, 한 건이 실패해도 나머지를 계속 처리하는지 확인합니다. */
@ExtendWith(MockitoExtension.class)
class AuctionSchedulerTest {

	@Mock
	private AuctionService auctionService;

	private AuctionScheduler scheduler;

	@BeforeEach
	void setUp() {
		scheduler = new AuctionScheduler(auctionService);
	}

	@Test
	void 마감된_경매를_한_건씩_종료한다() {
		given(auctionService.findIdsToClose()).willReturn(List.of(1L, 2L));

		scheduler.closeExpiredAuctions();

		then(auctionService).should().close(1L);
		then(auctionService).should().close(2L);
	}

	@Test
	void 마감된_경매가_없으면_아무것도_종료하지_않는다() {
		given(auctionService.findIdsToClose()).willReturn(List.of());

		scheduler.closeExpiredAuctions();

		then(auctionService).should(never()).close(any());
	}

	@Test
	void 버전_충돌이나_예상_못한_예외가_나도_다음_경매를_계속_처리한다() {
		given(auctionService.findIdsToClose()).willReturn(List.of(1L, 2L, 3L, 4L));
		// 1: 마감 직전 입찰과 겹침, 2: 그사이 삭제됨, 3: 예상 못 한 오류
		willThrow(new ObjectOptimisticLockingFailureException(Auction.class, 1L)).given(auctionService).close(1L);
		willThrow(new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND)).given(auctionService).close(2L);
		willThrow(new IllegalStateException("예상 못 한 오류")).given(auctionService).close(3L);

		scheduler.closeExpiredAuctions();

		then(auctionService).should().close(4L);
	}
}
