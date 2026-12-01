package com.team5.auction.chat.exception;

import org.springframework.http.HttpStatus;

import com.team5.auction.common.exception.ErrorCode;

/** 거래 채팅 에러코드 (R-120 ~ R-126) */
public enum ChatErrorCode implements ErrorCode {

	CHAT_NOT_PARTICIPANT(HttpStatus.FORBIDDEN, "거래 당사자만 채팅할 수 있습니다."),  // R-121
	CHAT_CLOSED(HttpStatus.CONFLICT, "끝난 거래에는 메시지를 보낼 수 없습니다."),  // R-122
	CHAT_MESSAGE_INVALID(HttpStatus.BAD_REQUEST, "메시지는 1~1,000자로 입력해 주세요.");  // R-123

	private final HttpStatus status;
	private final String message;

	ChatErrorCode(HttpStatus status, String message) {
		this.status = status;
		this.message = message;
	}

	@Override
	public HttpStatus status() {
		return status;
	}

	@Override
	public String code() {
		return name();
	}

	@Override
	public String message() {
		return message;
	}
}
