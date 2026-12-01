package com.team5.auction.trade.domain;

import com.team5.auction.common.entity.BaseEntity;
import com.team5.auction.user.domain.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * 채팅 메시지. 텍스트만, 수정·삭제 없음 (R-123). 담당: 거래
 * 이전 메시지는 id 커서로 불러온다 (R-125)
 */
@Getter
@Entity
@Table(indexes = @Index(name = "idx_chat_message_room", columnList = "room_id, id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatMessage extends BaseEntity {

	public static final int MAX_LENGTH = 1000;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id", nullable = false)
	private ChatRoom room;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "sender_id", nullable = false)
	private User sender;

	@Column(nullable = false, length = MAX_LENGTH)
	private String content;

	/** 길이 검증(1~1,000자, R-123)은 요청 DTO에서 한다 */
	public static ChatMessage create(ChatRoom room, User sender, String content) {
		ChatMessage message = new ChatMessage();
		message.room = room;
		message.sender = sender;
		message.content = content;
		return message;
	}

	public boolean isSentBy(Long userId) {
		return userId != null && userId.equals(sender.getId());
	}
}
