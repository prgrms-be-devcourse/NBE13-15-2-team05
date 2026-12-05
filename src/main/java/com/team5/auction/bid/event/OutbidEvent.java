package com.team5.auction.bid.event;

/**
 * 입찰 1건의 처리(자동입찰 계산 포함)가 끝난 뒤, 그 처리로 최고 입찰자 자리를 잃은 사람이 있으면 그 1명에게 발행 (즉시구매 포함).
 * 자동입찰 소진(EXHAUSTED)도 이 이벤트로 알린다 (R-109, R-112). → OUTBID
 */
public record OutbidEvent(Long auctionId, String auctionTitle, Long userId, long newPrice) {
}
