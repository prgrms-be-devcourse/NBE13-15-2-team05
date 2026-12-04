package com.team5.auction.bid.event;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.team5.auction.auction.event.AuctionCanceledEvent;
import com.team5.auction.auction.event.AuctionFailedEvent;
import com.team5.auction.bid.service.AutoBidService;
import com.team5.auction.trade.event.TradeCreatedEvent;
import com.team5.auction.user.event.UserWithdrawnEvent;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 경매 종료·탈퇴가 커밋되면 걸린 자동입찰을 정리한다 (R-111, R-113, 계약서 9.2, 9.4).
 *
 * <p>새 이벤트를 만들지 않고 기존 종료 이벤트를 받는다. 정리가 늦거나 실패해도 대신 입찰은 일어나지 않는다.
 * 끝난 경매에는 입찰이 들어오지 않고(R-17), 탈퇴 회원의 자동입찰은 대신 입찰 때 CANCELED로 정리되기 때문이다.
 * 그래서 실패는 로그만 남기고 원래 처리에 영향을 주지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AutoBidEventListener {

	private final AutoBidService autoBidService;

	/** 마감 낙찰(SOLD), 즉시구매(BOUGHT_NOW) */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void handle(TradeCreatedEvent e) {
		endAll(e.auctionId());
	}

	/** 마감 유찰(FAILED) */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void handle(AuctionFailedEvent e) {
		endAll(e.auctionId());
	}

	/** 판매자 취소, 운영자 강제 취소 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void handle(AuctionCanceledEvent e) {
		endAll(e.auctionId());
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void handle(UserWithdrawnEvent e) {
		try {
			autoBidService.cancelAll(e.userId());
		} catch (RuntimeException ex) {
			log.warn("탈퇴 회원 자동입찰 정리 실패. userId={}", e.userId(), ex);
		}
	}

	private void endAll(Long auctionId) {
		try {
			autoBidService.endAll(auctionId);
		} catch (RuntimeException ex) {
			log.warn("경매 종료 자동입찰 정리 실패. auctionId={}", auctionId, ex);
		}
	}
}
