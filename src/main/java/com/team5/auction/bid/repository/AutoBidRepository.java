package com.team5.auction.bid.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.team5.auction.bid.domain.AutoBid;
import com.team5.auction.bid.domain.AutoBidStatus;

public interface AutoBidRepository extends JpaRepository<AutoBid, Long> {

	/** 같은 경매에 이미 ACTIVE 자동입찰이 있는지 (R-100) */
	boolean existsByAuctionIdAndBidderIdAndStatus(Long auctionId, Long bidderId, AutoBidStatus status);

	/** 가장 최근에 건 자동입찰 (R-100 조회) */
	Optional<AutoBid> findFirstByAuctionIdAndBidderIdOrderByIdDesc(Long auctionId, Long bidderId);

	/** 취소 대상. ACTIVE는 하나뿐이지만 동시에 두 번 걸린 경우에도 터지지 않게 최근 것 하나만 본다 */
	Optional<AutoBid> findFirstByAuctionIdAndBidderIdAndStatusOrderByIdDesc(Long auctionId, Long bidderId,
		AutoBidStatus status);

	/**
	 * 경매에 걸린 자동입찰을 이기는 순서로 (R-105). 최대 금액이 크고, 같으면 먼저 건 쪽(id가 작은 쪽)이 앞이다.
	 * 탈퇴 여부를 보므로 건 사람을 함께 불러온다.
	 */
	@EntityGraph(attributePaths = "bidder")
	List<AutoBid> findByAuctionIdAndStatusOrderByMaxAmountDescIdAsc(Long auctionId, AutoBidStatus status);

	/** 탈퇴한 회원이 걸어 둔 자동입찰 (R-113) */
	List<AutoBid> findByBidderIdAndStatus(Long bidderId, AutoBidStatus status);
}
