package com.team5.auction.bid.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.bid.domain.AutoBid;
import com.team5.auction.bid.domain.AutoBidStatus;
import com.team5.auction.bid.domain.Bid;
import com.team5.auction.bid.event.AutoBidFailedEvent;
import com.team5.auction.bid.exception.BidErrorCode;
import com.team5.auction.bid.repository.AutoBidRepository;
import com.team5.auction.bid.repository.BidRepository;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.point.service.PointService;
import com.team5.auction.user.domain.User;

import lombok.RequiredArgsConstructor;

/**
 * 들어온 입찰이 반영된 뒤 걸려 있는 자동입찰이 대신 입찰한다 (R-104 ~ R-109, R-113, 계약서 9.3).
 *
 * <p>자동입찰끼리 주고받지 않고 한 번에 계산한다 (R-105, 기술서 9.6).
 * 지금 1등(들어온 입찰)과 자동입찰 중 최대 금액이 가장 큰 쪽이 이기고, 이긴 쪽은 "2등 금액 + 최소 단위"(자기 최대 금액까지)로 들어간다.
 * 그래서 입찰 한 건에 대신 입찰은 많아야 한 번이다. 입찰과 같은 트랜잭션이라 version 충돌 규칙(R-16)도 그대로 따른다.
 */
@Component
@RequiredArgsConstructor
public class AutoBidProcessor {

	private final AutoBidRepository autoBidRepository;
	private final BidRepository bidRepository;
	private final BidUnitPolicy bidUnitPolicy;
	private final PointService pointService;
	private final ApplicationEventPublisher eventPublisher;

	/**
	 * 대신 입찰 결과.
	 *
	 * @param extended        대신 입찰로 마감이 연장됐는지 (R-106, R-30)
	 * @param failedBidderIds 잔액이 모자라 FAILED로 끝난 자동입찰의 주인. OUTBID를 따로 보내지 않는다 (R-108)
	 */
	public record Result(boolean extended, Set<Long> failedBidderIds) {

		public static final Result NONE = new Result(false, Set.of());

		public boolean failed(Long userId) {
			return failedBidderIds.contains(userId);
		}
	}

	/**
	 * 1등이 막 정해진 ACTIVE 경매에서 부른다. 들어온 입찰의 경매 반영·홀딩·Bid 저장은 이미 끝나 있어야 한다.
	 * 대신 입찰을 못 해도 들어온 입찰은 그대로 성공한다 (R-104, R-108).
	 */
	public Result respond(Auction auction, LocalDateTime now) {
		User leader = auction.getHighestBidder();
		if (leader == null) {
			return Result.NONE;
		}

		// 1. 1등의 자동입찰과 도전하는 자동입찰을 나눈다. 목록은 이기는 순서(최대 금액 큰 순, 같으면 id 작은 순)다
		List<AutoBid> autoBids = autoBidRepository.findByAuctionIdAndStatusOrderByMaxAmountDescIdAsc(
			auction.getId(), AutoBidStatus.ACTIVE);
		@Nullable AutoBid leaderAuto = findOwnedBy(autoBids, leader);
		List<AutoBid> challengers = splitChallengers(autoBids, leader);
		// 1등이 버틸 수 있는 금액. 들어온 입찰 금액, 또는 1등 자동입찰 최대 금액 중 큰 쪽
		long price = auction.getCurrentPrice();
		long leaderLimit = leaderAuto == null ? price : Math.max(price, leaderAuto.getMaxAmount());

		// 2. 이기는 도전자가 대신 입찰한다. 잔액이 모자라면 그 자동입찰만 FAILED로 빼고 다음 도전자로 다시 찾는다
		Set<Long> failed = new HashSet<>();
		@Nullable AutoBid winner;
		while ((winner = nextWinner(challengers, leaderLimit, leaderAuto)) != null) {
			long amount = bidAmount(winner, challengers, leaderLimit);
			if (!lockPoints(auction, leader, winner, amount)) {
				failed.add(winner.getBidder().getId());
				continue;
			}
			boolean extended = placeFor(auction, winner, amount, now);
			endLosers(leaderAuto, challengers);
			return new Result(extended, failed);
		}

		// 3. 1등이 지켰다. 남은 도전자는 1등을 넘을 수 없으므로 끝낸다 (R-109)
		challengers.forEach(AutoBid::exhaust);
		return new Result(false, failed);
	}

	/** 1등의 자동입찰. 없으면 null */
	private @Nullable AutoBid findOwnedBy(List<AutoBid> autoBids, User leader) {
		return autoBids.stream()
			.filter(autoBid -> autoBid.isOwnedBy(leader.getId()))
			.findFirst()
			.orElse(null);
	}

	/** 1등 것을 뺀 자동입찰. 탈퇴한 사람의 자동입찰은 도전자에서 빼고 CANCELED로 정리한다 */
	private List<AutoBid> splitChallengers(List<AutoBid> autoBids, User leader) {
		List<AutoBid> challengers = new ArrayList<>();
		for (AutoBid autoBid : autoBids) {
			if (autoBid.isOwnedBy(leader.getId())) {
				continue;
			}
			if (autoBid.getBidder().isWithdrawn()) {
				// 탈퇴 커밋과 정리 리스너 사이에 들어온 입찰이면 여기서 정리한다 (R-113, 계약서 9.2)
				autoBid.cancel();
			} else {
				challengers.add(autoBid);
			}
		}
		return challengers;
	}

	/** 가장 센 도전자가 1등을 이기면 목록에서 빼서 돌려준다. 못 이기면 null (R-104, R-105) */
	private @Nullable AutoBid nextWinner(List<AutoBid> challengers, long leaderLimit, @Nullable AutoBid leaderAuto) {
		if (challengers.isEmpty()) {
			return null;
		}
		AutoBid top = challengers.get(0);
		boolean wins = top.getMaxAmount() > leaderLimit
			|| (top.getMaxAmount() == leaderLimit && !leaderWinsTie(top, leaderAuto, leaderLimit));
		return wins ? challengers.remove(0) : null;
	}

	/**
	 * 최대 금액이 같을 때 1등이 지키는지.
	 * 1등이 직접 넣은 입찰 금액이 한도면 1등이 지킨다 (R-104). 1등 자동입찰이 한도면 먼저 건 사람이 이긴다 (R-105)
	 */
	private boolean leaderWinsTie(AutoBid challenger, @Nullable AutoBid leaderAuto, long leaderLimit) {
		boolean limitIsDirectBid = leaderAuto == null || leaderAuto.getMaxAmount() < leaderLimit;
		if (limitIsDirectBid) {
			return true;
		}
		return leaderAuto.getId() < challenger.getId();
	}

	/** 이긴 쪽이 들어갈 금액. 2등(1등 한도와 남은 도전자 중 큰 쪽) + 최소 단위, 자기 최대 금액까지 (R-105) */
	private long bidAmount(AutoBid winner, List<AutoBid> challengers, long leaderLimit) {
		long runnerUp = challengers.isEmpty() ? leaderLimit : Math.max(leaderLimit, challengers.get(0).getMaxAmount());
		return Math.min(runnerUp + bidUnitPolicy.unitFor(runnerUp), winner.getMaxAmount());
	}

	/**
	 * 이긴 자동입찰 주인의 포인트를 묶고 1등의 포인트를 푼다. 잔액이 모자라면 자동입찰을 FAILED로 끝내고 false (R-108).
	 * 포인트를 먼저 확인하고, 묶였을 때만 경매에 반영한다. 반대로 하면 실패했을 때 현재가·마감 시각을 되돌릴 수 없다 (계약서 9.3)
	 */
	private boolean lockPoints(Auction auction, User leader, AutoBid winner, long amount) {
		User bidder = winner.getBidder();
		if (!pointService.tryLockForBid(auction.getId(), bidder.getId(), amount, leader.getId(),
			auction.getCurrentPrice())) {
			winner.fail();
			eventPublisher.publishEvent(new AutoBidFailedEvent(auction.getId(), auction.getTitle(), bidder.getId(),
				winner.getMaxAmount()));
			return false;
		}
		// tryLockForBid가 같은 영속성 컨텍스트의 bidder를 FOR UPDATE로 다시 읽으므로 나눈 뒤에 커밋된 탈퇴가 여기서 보인다.
		// 이미 포인트를 묶었으므로 되돌리려면 들어온 입찰까지 롤백해야 한다. 드문 경우라 충돌(409)로 돌려보내고,
		// 다시 입찰하면 splitChallengers에서 CANCELED로 정리된다
		if (bidder.isWithdrawn()) {
			throw new BusinessException(BidErrorCode.BID_CONFLICT);
		}
		return true;
	}

	/** 이긴 자동입찰 주인 이름으로 경매에 반영하고 입찰 기록을 남긴다. 마감이 연장됐으면 true (R-106) */
	private boolean placeFor(Auction auction, AutoBid winner, long amount, LocalDateTime now) {
		User bidder = winner.getBidder();
		boolean extended = auction.applyBid(bidder, amount, now);
		bidRepository.save(Bid.createAuto(auction, bidder, amount, now));
		return extended;
	}

	/** 도전자가 이겼다. 진 1등 자동입찰과 남은 도전자는 더 대신 입찰할 수 없다 (R-109). 남은 도전자는 모두 최대 금액이 새 현재가 이하다 */
	private void endLosers(@Nullable AutoBid leaderAuto, List<AutoBid> challengers) {
		if (leaderAuto != null) {
			leaderAuto.exhaust();
		}
		challengers.forEach(AutoBid::exhaust);
	}
}
