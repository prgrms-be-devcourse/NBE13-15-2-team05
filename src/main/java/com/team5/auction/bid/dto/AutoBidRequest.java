package com.team5.auction.bid.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** POST /api/auctions/{id}/auto-bid 요청. 단위·범위 검사(R-102)는 서비스에서 합니다. */
public record AutoBidRequest(
	@NotNull @Positive Long maxAmount
) {
}
