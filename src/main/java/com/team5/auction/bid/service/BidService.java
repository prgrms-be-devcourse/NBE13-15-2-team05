package com.team5.auction.bid.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.auction.repository.AuctionRepository;

import com.team5.auction.bid.dto.AdminBidResponse;
import com.team5.auction.bid.dto.AuctionLiveResponse;
import com.team5.auction.bid.dto.BidHistoryResponse;
import com.team5.auction.bid.dto.BidResultResponse;
import com.team5.auction.bid.dto.MyBidResponse;
import com.team5.auction.bid.domain.Bid;
import com.team5.auction.bid.event.BidPlacedEvent;
import com.team5.auction.bid.event.OutbidEvent;
import com.team5.auction.bid.exception.BidErrorCode;
import com.team5.auction.bid.repository.BidRepository;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.point.service.PointService;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.trade.service.TradeService;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/** 입찰 서비스. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BidService {

	private final BidRepository bidRepository;
	private final AuctionRepository auctionRepository;
	private final UserRepository userRepository;
	private final BidUnitPolicy bidUnitPolicy;
	private final PointService pointService;
	private final TradeService tradeService;
	private final AutoBidProcessor autoBidProcessor;
	private final Clock clock;
	private final ApplicationEventPublisher eventPublisher;

	/**
	 * 입찰 (기술서 9.1). 즉시구매가 이상이면 즉시구매가로 낙찰 처리한다 (R-43, R-40).
	 * version 충돌(R-16)은 커밋 시점에 나므로 여기서 잡지 않는다.
	 */
	@Transactional
	public BidResultResponse placeBid(Long auctionId, Long bidderId, long amount) {
		LocalDateTime now = LocalDateTime.now(clock);

		// 1. 마감 여부 (R-17)
		Auction auction = auctionRepository.findById(auctionId)
			.orElseThrow(() -> new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND));
		if (!auction.isOpenAt(now)) {
			throw new BusinessException(BidErrorCode.AUCTION_CLOSED);
		}

		// 2. 입찰 자격 (R-10, R-11, R-19, R-78)
		User bidder = userRepository.findById(bidderId)
			.orElseThrow(() -> new BusinessException(UserErrorCode.USER_NOT_FOUND));
		validateBidder(auction, bidder);

		// 3. 금액 (R-12, R-13). 즉시구매가 이상이면 즉시구매가로 처리 (R-43)
		boolean buyNow = auction.reachesBuyNow(amount);
		long price = buyNow ? auction.getBuyNowPrice() : amount;
		if (!buyNow && amount < minimumNextBid(auction)) {
			throw new BusinessException(BidErrorCode.BID_TOO_LOW);
		}

		// 4. 경매 반영 + 마감 연장 (R-30). 포인트보다 먼저 DB에 반영해 version 충돌을 여기서 확인한다 (R-16).
		//    경매는 락 없이 읽어서 이미 지난 최고 입찰자를 보고 있을 수 있다. 포인트는 FOR UPDATE로 최신 잔액을 읽으므로,
		//    충돌 확인 없이 포인트부터 처리하면 이미 홀딩이 풀린 이전 입찰자를 또 풀려다 500이 난다.
		//    먼저 반영하면 늦은 입찰은 앞선 입찰이 커밋될 때까지 기다렸다가 version 충돌(409)로 끝난다.
		User prevBidder = auction.getHighestBidder();
		long prevAmount = auction.getCurrentPrice();
		boolean extended = auction.applyBid(bidder, price, now);
		auctionRepository.flush();

		// 5. 포인트 홀딩 + 이전 최고 입찰자 해제 (R-14, R-20, R-21). 포인트가 모자라면 4번 반영까지 함께 롤백된다
		pointService.lockForBid(auctionId, bidderId, price,
			prevBidder == null ? null : prevBidder.getId(),
			prevBidder == null ? 0 : prevAmount);
		// 탈퇴 여부를 잠근 뒤의 최신 값으로 한 번 더 확인한다 (R-78, 계약서 9.1).
		// lockForBid가 같은 영속성 컨텍스트의 bidder를 FOR UPDATE로 다시 읽으므로, 2번 검증 직후 탈퇴가 커밋됐으면 여기서 보인다.
		// 던지면 4번 경매 반영과 홀딩이 함께 롤백된다. 입찰이 먼저 잠갔으면 탈퇴 쪽이 묶인 포인트를 보고 거절한다
		if (bidder.isWithdrawn()) {
			throw new BusinessException(UserErrorCode.USER_WITHDRAWN);
		}
		Bid bid = bidRepository.save(Bid.create(auction, bidder, price, now));

		// 6. 즉시구매가 도달 시 낙찰·거래 생성 (R-40, R-42)
		Long tradeId = null;
		if (buyNow) {
			auction.markBoughtNow();
			Trade trade = tradeService.createTrade(auction, bidder, TradeType.BUY_NOW, price);
			tradeId = trade.getId();
		}

		// (심화) 걸려 있는 자동입찰이 같은 트랜잭션에서 대신 입찰한다 (R-104, R-105, 계약서 9.3).
		//    즉시구매로 끝났으면 하지 않는다. 자동입찰 최대 금액은 즉시구매가 미만이라 즉시구매를 넘을 수 없다 (R-102)
		AutoBidProcessor.Result auto = buyNow ? AutoBidProcessor.Result.NONE : autoBidProcessor.respond(auction, now);
		extended |= auto.extended();

		// 7. 커밋은 메서드가 끝날 때 @Transactional이 한다.
		//    version 충돌은 4번 flush에서 나므로 여기서 잡지 않고 BidExceptionHandler가 409(BID_CONFLICT)로 바꾼다 (R-16)

		// 8. 처리 전 최고 입찰자가 자리를 잃었으면 OUTBID 알림 1건 (즉시구매 포함, R-112).
		//    자동입찰로 자리를 지켰으면 보내지 않고, 들어온 입찰이 바로 밀린 것은 응답 highest = false로 알린다.
		//    대신 입찰할 잔액이 모자라 밀린 사람은 AUTO_BID_FAILED만 받는다 (R-108).
		//    트랜잭션 안에서 발행하고, 알림 쪽이 커밋 후(AFTER_COMMIT)에 받으므로 롤백되면 알림도 가지 않는다
		if (prevBidder != null && !auction.isHighestBidder(prevBidder.getId()) && !auto.failed(prevBidder.getId())) {
			eventPublisher.publishEvent(
				new OutbidEvent(auctionId, auction.getTitle(), prevBidder.getId(), auction.getCurrentPrice()));
		}

		// (심화) 경매를 보고 있는 화면에 실시간 현재가 전송. OUTBID와 같이 커밋 후에 보내므로 롤백된 입찰은 나가지 않는다
		eventPublisher.publishEvent(new BidPlacedEvent(auctionId, auction.getCurrentPrice(), minimumNextBid(auction),
			auction.getBidCount(), auction.getEndAt(), extended, auction.getStatus()));

		return BidResultResponse.of(bid, auction, extended, tradeId);
	}

	/**
	 * 즉시구매. 즉시구매가로 입찰한 것과 똑같이 처리한다 (R-44).
	 * 마감·자격 검증, 포인트, 거래 생성, OUTBID 알림은 모두 placeBid가 한다.
	 *
	 * <p>같은 클래스 안 호출이라 placeBid의 @Transactional이 적용되지 않으므로 여기에 붙인다.
	 * 경매는 같은 영속성 컨텍스트에서 다시 조회되므로 쿼리가 추가로 나가지 않는다.
	 */
	@Transactional
	public BidResultResponse buyNow(Long auctionId, Long bidderId) {
		Auction auction = auctionRepository.findById(auctionId)
			.orElseThrow(() -> new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND));

		// 즉시구매가가 없거나 현재가가 이미 즉시구매가에 도달했으면 불가 (R-03, R-45)
		if (!auction.canBuyNow()) {
			throw new BusinessException(BidErrorCode.BUY_NOW_NOT_AVAILABLE);
		}

		return placeBid(auctionId, bidderId, auction.getBuyNowPrice());
	}

	/** 실시간 현재가 구독을 시작할 때 보내는 현재 상태 */
	public AuctionLiveResponse getLiveState(Long auctionId) {
		Auction auction = auctionRepository.findById(auctionId)
			.orElseThrow(() -> new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND));
		return AuctionLiveResponse.of(auction, minimumNextBid(auction));
	}

	/** 경매의 입찰 내역 (R-18) */
	public Page<BidHistoryResponse> getBids(Long auctionId, @Nullable Long viewerId, Pageable pageable) {
		validateAuctionExists(auctionId);
		return bidRepository.findByAuctionId(auctionId, pageable)
			.map(bid -> BidHistoryResponse.of(bid, viewerId));
	}

	/** 내 입찰 목록 */
	public Page<MyBidResponse> getMyBids(Long bidderId, Pageable pageable) {
		return bidRepository.findWithAuctionByBidderId(bidderId, pageable)
			.map(bid -> MyBidResponse.of(bid, bidderId));
	}

	/** 운영자용 입찰 내역 (R-18) */
	public Page<AdminBidResponse> getBidsForAdmin(Long auctionId, Pageable pageable) {
		validateAuctionExists(auctionId);
		return bidRepository.findWithBidderByAuctionId(auctionId, pageable)
			.map(AdminBidResponse::from);
	}

	private void validateBidder(Auction auction, User bidder) {
		// 탈퇴 후 남은 액세스 토큰으로 온 요청을 막는다 (R-78). 즉시구매도 이 경로를 지난다
		if (bidder.isWithdrawn()) {
			throw new BusinessException(UserErrorCode.USER_WITHDRAWN);
		}
		if (auction.isSeller(bidder.getId())) {
			throw new BusinessException(BidErrorCode.SELF_BID_NOT_ALLOWED);
		}
		if (auction.isHighestBidder(bidder.getId())) {
			throw new BusinessException(BidErrorCode.ALREADY_HIGHEST_BIDDER);
		}
		if (!bidder.hasAddress()) {
			throw new BusinessException(BidErrorCode.ADDRESS_REQUIRED);
		}
	}

	private long minimumNextBid(Auction auction) {
		return auction.minimumBid(bidUnitPolicy.unitFor(auction.getCurrentPrice()));
	}

	private void validateAuctionExists(Long auctionId) {
		if (!auctionRepository.existsById(auctionId)) {
			throw new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND);
		}
	}
}