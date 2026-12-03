package com.team5.auction.bid.dto;

import java.time.LocalDateTime;

import com.team5.auction.bid.domain.Bid;
import com.team5.auction.user.domain.User;

/**
 * 운영자용 입찰 내역. 실제 입찰자를 포함합니다(R-18).
 *
 * @param auto 자동입찰이 대신 한 입찰인지 (R-106). 공개 내역에는 넣지 않는다
 */
public record AdminBidResponse(
	Long bidId,
	long amount,
	LocalDateTime bidAt,
	boolean auto,
	Bidder bidder
) {

	/** 입찰자를 함께 불러온 Bid로 만든다 (findWithBidderByAuctionId) */
	public static AdminBidResponse from(Bid bid) {
		return new AdminBidResponse(bid.getId(), bid.getAmount(), bid.getBidAt(), bid.isAuto(),
			Bidder.from(bid.getBidder()));
	}

	/** 탈퇴 회원은 닉네임 대신 "탈퇴한 회원"으로 보인다 (R-79). 이메일은 익명화된 값 그대로 둔다 */
	public record Bidder(Long id, String nickname, String email) {

		public static Bidder from(User user) {
			return new Bidder(user.getId(), user.displayName(), user.getEmail());
		}
	}
}
