package com.team5.auction.bid.domain;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.common.entity.BaseEntity;
import com.team5.auction.user.domain.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 자동입찰 (R-100 ~ R-112). 담당: 입찰
 * 유저당 경매 하나에 ACTIVE 하나만 둔다 (R-100). 취소 후 다시 걸 수 있으므로 DB unique 대신 서비스에서 확인한다.
 * 최대 금액이 같으면 먼저 건 쪽(id가 작은 쪽)이 이긴다 (R-105)
 */
@Getter
@Entity
@Table(indexes = {
	@Index(name = "idx_auto_bid_auction_status", columnList = "auction_id, status"),
	@Index(name = "idx_auto_bid_bidder", columnList = "bidder_id, id")
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AutoBid extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "auction_id", nullable = false)
	private Auction auction;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "bidder_id", nullable = false)
	private User bidder;

	/** 최대 금액. 본인만 본다 (R-110). 범위 검증(R-102)은 서비스에서 한다 */
	@Column(nullable = false)
	private long maxAmount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private AutoBidStatus status;

	public static AutoBid create(Auction auction, User bidder, long maxAmount) {
		AutoBid autoBid = new AutoBid();
		autoBid.auction = auction;
		autoBid.bidder = bidder;
		autoBid.maxAmount = maxAmount;
		autoBid.status = AutoBidStatus.ACTIVE;
		return autoBid;
	}

	public boolean isActive() {
		return status == AutoBidStatus.ACTIVE;
	}

	/** 이 금액까지 대신 입찰할 수 있는지 (R-104) */
	public boolean canBid(long amount) {
		return isActive() && amount <= maxAmount;
	}

	public boolean isOwnedBy(Long userId) {
		return userId != null && userId.equals(bidder.getId());
	}

	/** 상대가 최대 금액을 넘김 (R-109) */
	public void exhaust() {
		finish(AutoBidStatus.EXHAUSTED);
	}

	/** 대신 입찰할 잔액 부족 (R-108) */
	public void fail() {
		finish(AutoBidStatus.FAILED);
	}

	/** 본인 취소 (R-110), 탈퇴 (R-113). 이미 한 입찰은 남는다 */
	public void cancel() {
		finish(AutoBidStatus.CANCELED);
	}

	/** 경매 종료 (R-111, 계약서 9.4) */
	public void end() {
		finish(AutoBidStatus.ENDED);
	}

	/** ACTIVE가 아닌데 바꾸려 하면 코드 버그다. 취소 요청처럼 사용자 입력이면 서비스에서 isActive로 먼저 거른다 */
	private void finish(AutoBidStatus next) {
		if (!isActive()) {
			throw new IllegalStateException("이미 끝난 자동입찰입니다. id=" + id + ", status=" + status);
		}
		this.status = next;
	}
}
