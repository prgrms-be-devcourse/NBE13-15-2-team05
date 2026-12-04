package com.team5.auction.bid.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.team5.auction.bid.domain.AutoBid;
import com.team5.auction.bid.domain.AutoBidStatus;

public interface AutoBidRepository extends JpaRepository<AutoBid, Long> {

	/**
	 * 경매에 걸린 자동입찰을 이기는 순서로 (R-105). 최대 금액이 크고, 같으면 먼저 건 쪽(id가 작은 쪽)이 앞이다.
	 * 탈퇴 여부를 보므로 건 사람을 함께 불러온다.
	 */
	@EntityGraph(attributePaths = "bidder")
	List<AutoBid> findByAuctionIdAndStatusOrderByMaxAmountDescIdAsc(Long auctionId, AutoBidStatus status);
}
