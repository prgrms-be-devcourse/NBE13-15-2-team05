package com.team5.auction.bid.event;

/** 자동입찰이 대신 입찰할 잔액이 모자라 FAILED가 됐을 때 발행 (R-108). → AUTO_BID_FAILED: 자동입찰 건 사람 */
public record AutoBidFailedEvent(Long auctionId, String auctionTitle, Long userId, long maxAmount) {
}
