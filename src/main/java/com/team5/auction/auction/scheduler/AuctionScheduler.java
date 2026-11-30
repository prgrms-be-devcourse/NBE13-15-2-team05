package com.team5.auction.auction.scheduler;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.team5.auction.auction.service.AuctionService;
import com.team5.auction.common.exception.BusinessException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 경매 종료 스케줄러 (R-41). 스케줄링은 AuctionApplication의 @EnableScheduling으로 켜져 있다 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuctionScheduler {

	private final AuctionService auctionService;

	/**
	 * 마감 지난 진행 중 경매를 종료한다. 입찰이 있으면 SOLD + 거래 생성, 없으면 FAILED.
	 * 경매마다 별도 트랜잭션(AuctionService.close)이라, 한 건이 실패해도 나머지는 계속 처리한다.
	 */
	@Scheduled(fixedDelay = 1, timeUnit = TimeUnit.MINUTES)    // 1분
	public void closeExpiredAuctions() {
		List<Long> auctionIds = auctionService.findIdsToClose();

		for (Long auctionId : auctionIds) {
			try {
				auctionService.close(auctionId);
			} catch (BusinessException | ConcurrencyFailureException e) {
				// 마감 직전 입찰과 겹친 경우(version 충돌) 등. 경매는 ACTIVE로 남아 다음 실행 때 다시 처리된다
				log.info("경매 종료 건너뜀. auctionId={}, msg={}", auctionId, e.getMessage());
			} catch (Exception e) {
				log.error("경매 종료 실패. auctionId={}", auctionId, e);
			}
		}
	}
}
