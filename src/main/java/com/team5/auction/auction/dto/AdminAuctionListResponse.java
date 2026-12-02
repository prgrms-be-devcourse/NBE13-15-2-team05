package com.team5.auction.auction.dto;

import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.user.domain.User;
import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;

public record AdminAuctionListResponse(
	Long id,
	String title,
	String sellerNickname,
	String buyerNickname,
	String thumbnailUrl,
	String categoryName,
	long currentPrice,
	@Nullable Long buyNowPrice,
	int bidCount,
	AuctionStatus status,
	LocalDateTime endAt
) {
	/**
	 * JPQL(select new)에서 판매자 엔티티를 받아 쓰는 생성자.
	 * 닉네임은 displayName()으로 만들어 탈퇴 회원은 "탈퇴한 회원"으로 보인다 (R-79).
	 */
	public AdminAuctionListResponse(
			Long id,
			String title,
			User seller,
			User buyer,
			String thumbnailUrl,
			String categoryName,
			long currentPrice,
			@Nullable Long buyNowPrice,
			int bidCount,
			AuctionStatus status,
			LocalDateTime endAt) {
		this(id, title, seller.displayName(), buyer != null?buyer.displayName() : null, thumbnailUrl, categoryName,
			currentPrice, buyNowPrice, bidCount, status, endAt);
	}
}
