package com.team5.auction.bid.dto;

import java.time.LocalDateTime;

import org.jspecify.annotations.Nullable;

import com.team5.auction.bid.domain.AutoBid;
import com.team5.auction.bid.domain.AutoBidStatus;

/**
 * 내 자동입찰. 최대 금액은 본인만 보므로 본인 응답에만 쓴다 (R-110).
 *
 * @param bid 걸 때 바로 입찰했으면 그 결과 (R-103). 이미 최고 입찰자였거나 조회할 때는 null
 */
public record AutoBidResponse(
	long maxAmount,
	AutoBidStatus status,
	LocalDateTime createdAt,
	@Nullable BidResultResponse bid
) {

	public static AutoBidResponse of(AutoBid autoBid, @Nullable BidResultResponse bid) {
		return new AutoBidResponse(autoBid.getMaxAmount(), autoBid.getStatus(), autoBid.getCreatedAt(), bid);
	}
}
