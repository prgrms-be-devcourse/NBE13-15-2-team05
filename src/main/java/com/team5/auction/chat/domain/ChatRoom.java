package com.team5.auction.chat.domain;

import org.jspecify.annotations.Nullable;

import com.team5.auction.common.entity.BaseEntity;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeStatus;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 거래 채팅방. 거래 하나에 하나, 구매자·판매자 1:1이다 (R-120). 담당: 거래
 * 안 읽은 개수는 각자 마지막으로 읽은 메시지 id 이후 개수로 센다 (R-124)
 */
@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatRoom extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "trade_id", nullable = false, unique = true)
	private Trade trade;

	private @Nullable Long buyerLastReadMessageId;

	private @Nullable Long sellerLastReadMessageId;

	/** TradeCreatedEvent를 받아 만들고, 방이 없는 기존 거래는 첫 조회 때 만든다 (계약서 9.7) */
	public static ChatRoom create(Trade trade) {
		ChatRoom room = new ChatRoom();
		room.trade = trade;
		return room;
	}

	/** 구매자·판매자인지 (R-121). 운영자 읽기 허용은 서비스에서 판단한다 */
	public boolean isParticipant(@Nullable Long userId) {
		return isBuyer(userId) || isSeller(userId);
	}

	/** 메시지를 보낼 수 있는 거래 상태인지 (R-122) */
	public boolean isOpen() {
		TradeStatus status = trade.getStatus();
		return status == TradeStatus.PAID || status == TradeStatus.SHIPPED;
	}

	/** 내가 마지막으로 읽은 메시지 id. 당사자가 아니거나 읽은 적 없으면 null */
	public @Nullable Long lastReadMessageIdOf(@Nullable Long userId) {
		if (isBuyer(userId)) {
			return buyerLastReadMessageId;
		}
		if (isSeller(userId)) {
			return sellerLastReadMessageId;
		}
		return null;
	}

	/** 읽음 처리. 더 앞의 id로는 되돌리지 않는다 (R-124) */
	public void markRead(Long userId, Long messageId) {
		if (isBuyer(userId)) {
			buyerLastReadMessageId = max(buyerLastReadMessageId, messageId);
		} else if (isSeller(userId)) {
			sellerLastReadMessageId = max(sellerLastReadMessageId, messageId);
		}
	}

	private boolean isBuyer(@Nullable Long userId) {
		return userId != null && userId.equals(trade.getBuyer().getId());
	}

	private boolean isSeller(@Nullable Long userId) {
		return userId != null && userId.equals(trade.getSeller().getId());
	}

	private static Long max(@Nullable Long current, Long next) {
		return current == null || next > current ? next : current;
	}
}
