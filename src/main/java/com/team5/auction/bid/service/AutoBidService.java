package com.team5.auction.bid.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.auction.repository.AuctionRepository;
import com.team5.auction.bid.domain.AutoBid;
import com.team5.auction.bid.domain.AutoBidStatus;
import com.team5.auction.bid.dto.AutoBidResponse;
import com.team5.auction.bid.dto.BidResultResponse;
import com.team5.auction.bid.exception.BidErrorCode;
import com.team5.auction.bid.repository.AutoBidRepository;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/** 자동입찰 걸기·조회·취소와 종료 정리 (R-100 ~ R-113). 대신 입찰 계산은 AutoBidProcessor가 한다 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AutoBidService {

	/** 최대 금액 단위 (R-102) */
	private static final long AMOUNT_UNIT = 100;

	private final AutoBidRepository autoBidRepository;
	private final AuctionRepository auctionRepository;
	private final UserRepository userRepository;
	private final BidService bidService;
	private final BidUnitPolicy bidUnitPolicy;
	private final Clock clock;

	/**
	 * 자동입찰 걸기 (R-100 ~ R-103).
	 * 최고 입찰자가 아니면 바로 한 번 입찰한다. 그 입찰은 placeBid를 그대로 지나므로 포인트·version 충돌·대신 입찰 규칙이 같다
	 */
	@Transactional
	public AutoBidResponse register(Long auctionId, Long userId, long maxAmount) {
		Auction auction = auctionRepository.findById(auctionId)
			.orElseThrow(() -> new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND));
		if (!auction.isOpenAt(LocalDateTime.now(clock))) {
			throw new BusinessException(BidErrorCode.AUCTION_CLOSED);
		}
		User user = userRepository.findById(userId)
			.orElseThrow(() -> new BusinessException(UserErrorCode.USER_NOT_FOUND));
		validateBidder(auction, user);
		if (autoBidRepository.existsByAuctionIdAndBidderIdAndStatus(auctionId, userId, AutoBidStatus.ACTIVE)) {
			throw new BusinessException(BidErrorCode.AUTO_BID_ALREADY_EXISTS);
		}
		long minimumBid = auction.minimumBid(bidUnitPolicy.unitFor(auction.getCurrentPrice()));
		validateMaxAmount(auction, maxAmount, minimumBid);

		AutoBid autoBid = autoBidRepository.save(AutoBid.create(auction, user, maxAmount));

		// 이미 최고 입찰자면 입찰하지 않고 걸어만 둔다 (R-101, R-103)
		BidResultResponse bid = null;
		if (!auction.isHighestBidder(userId)) {
			bid = bidService.placeBid(auctionId, userId, firstBidAmount(auction, autoBid, minimumBid));
		}
		// 바로 한 입찰이 더 센 자동입찰에 밀렸으면 이 자동입찰은 이미 EXHAUSTED다
		return AutoBidResponse.of(autoBid, bid);
	}

	/** 가장 최근에 건 자동입찰 (R-100). 끝난 것도 상태와 함께 보여준다 */
	public AutoBidResponse getLatest(Long auctionId, Long userId) {
		return autoBidRepository.findFirstByAuctionIdAndBidderIdOrderByIdDesc(auctionId, userId)
			.map(autoBid -> AutoBidResponse.of(autoBid, null))
			.orElseThrow(() -> new BusinessException(BidErrorCode.AUTO_BID_NOT_FOUND));
	}

	/** 본인 취소 (R-110). 이미 한 입찰과 묶인 포인트는 그대로 남는다 */
	@Transactional
	public void cancel(Long auctionId, Long userId) {
		autoBidRepository.findFirstByAuctionIdAndBidderIdAndStatusOrderByIdDesc(auctionId, userId, AutoBidStatus.ACTIVE)
			.orElseThrow(() -> new BusinessException(BidErrorCode.AUTO_BID_NOT_FOUND))
			.cancel();
	}

	/**
	 * 경매가 끝나면 걸린 자동입찰을 모두 ENDED로 (R-111, 계약서 9.4).
	 * 경매 쪽 커밋 후 리스너에서 부르므로 새 트랜잭션을 연다 (계약서 6.2)
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void endAll(Long auctionId) {
		autoBidRepository.findByAuctionIdAndStatusOrderByMaxAmountDescIdAsc(auctionId, AutoBidStatus.ACTIVE)
			.forEach(AutoBid::end);
	}

	/** 탈퇴한 회원의 자동입찰을 모두 CANCELED로 (R-113, 계약서 9.2) */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void cancelAll(Long userId) {
		autoBidRepository.findByBidderIdAndStatus(userId, AutoBidStatus.ACTIVE)
			.forEach(AutoBid::cancel);
	}

	/** 자격은 일반 입찰과 같고, 최고 입찰자도 걸 수 있다 (R-101, R-78) */
	private void validateBidder(Auction auction, User user) {
		if (user.isWithdrawn()) {
			throw new BusinessException(UserErrorCode.USER_WITHDRAWN);
		}
		if (auction.isSeller(user.getId())) {
			throw new BusinessException(BidErrorCode.SELF_BID_NOT_ALLOWED);
		}
		if (!user.hasAddress()) {
			throw new BusinessException(BidErrorCode.ADDRESS_REQUIRED);
		}
	}

	/** 100원 단위, 최소 입찰가 이상, 즉시구매가 미만 (R-102) */
	private void validateMaxAmount(Auction auction, long maxAmount, long minimumBid) {
		@Nullable Long buyNowPrice = auction.getBuyNowPrice();
		if (maxAmount % AMOUNT_UNIT != 0 || maxAmount < minimumBid
			|| (buyNowPrice != null && maxAmount >= buyNowPrice)) {
			throw new BusinessException(BidErrorCode.AUTO_BID_AMOUNT_INVALID);
		}
	}

	/**
	 * 걸 때 바로 하는 입찰 금액 (R-103, R-105).
	 * 지금 최고 입찰자의 자동입찰보다 내 최대 금액이 크면 "그 최대 금액 + 단위"(내 최대 금액까지)로 들어간다.
	 * 최소 입찰가로 들어간 뒤 내 자동입찰이 다시 올리는 것과 결과가 같고, 같은 사람이 연달아 입찰하지 않는다.
	 * 지거나 같으면(먼저 건 쪽이 이김) 최소 입찰가로 들어가고, 상대 자동입찰이 placeBid 안에서 대신 입찰한다.
	 * 내 최대 금액을 그대로 입찰하지 않는 것은 공개 입찰 내역에 최대 금액이 드러나지 않게 하려는 것이다 (R-110)
	 */
	private long firstBidAmount(Auction auction, AutoBid mine, long minimumBid) {
		AutoBid rival = autoBidRepository
			.findByAuctionIdAndStatusOrderByMaxAmountDescIdAsc(auction.getId(), AutoBidStatus.ACTIVE).stream()
			.filter(autoBid -> !autoBid.getId().equals(mine.getId()) && !autoBid.getBidder().isWithdrawn())
			.findFirst()
			.orElse(null);
		if (rival == null || rival.getMaxAmount() >= mine.getMaxAmount()) {
			return minimumBid;
		}
		long rivalMax = rival.getMaxAmount();
		return Math.max(minimumBid, Math.min(rivalMax + bidUnitPolicy.unitFor(rivalMax), mine.getMaxAmount()));
	}
}
