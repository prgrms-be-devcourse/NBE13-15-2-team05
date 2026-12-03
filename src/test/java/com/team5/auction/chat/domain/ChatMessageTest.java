package com.team5.auction.chat.domain;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.team5.auction.chat.exception.ChatErrorCode;
import com.team5.auction.common.exception.BusinessException;

class ChatMessageTest {

	@Test
	void 천_자까지는_보낼_수_있다() {
		String content = "가".repeat(ChatMessage.MAX_LENGTH);

		assertThat(ChatMessage.create(null, null, content).getContent()).isEqualTo(content);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "   "})
	void 빈_메시지면_CHAT_MESSAGE_INVALID(String content) {
		assertThatThrownBy(() -> ChatMessage.create(null, null, content))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode")
			.isEqualTo(ChatErrorCode.CHAT_MESSAGE_INVALID);
	}

	@Test
	void 천_자를_넘으면_CHAT_MESSAGE_INVALID() {
		String content = "가".repeat(ChatMessage.MAX_LENGTH + 1);

		assertThatThrownBy(() -> ChatMessage.create(null, null, content))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode")
			.isEqualTo(ChatErrorCode.CHAT_MESSAGE_INVALID);
	}
}
