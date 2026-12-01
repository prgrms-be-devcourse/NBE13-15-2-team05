package com.team5.auction.trade.exception;

import org.springframework.http.HttpStatus;

import com.team5.auction.common.exception.ErrorCode;

public enum TradeErrorCode implements ErrorCode {

	TRADE_NOT_FOUND(HttpStatus.NOT_FOUND, "거래를 찾을 수 없습니다."),
	TRADE_NOT_PARTICIPANT(HttpStatus.FORBIDDEN, "거래 당사자가 아닙니다."),
	TRADE_INVALID_STATUS(HttpStatus.CONFLICT, "현재 거래 상태에서는 처리할 수 없습니다."),  // R-55

	// ---- 심화: 채팅 (R-121~R-123) ----
	CHAT_NOT_PARTICIPANT(HttpStatus.FORBIDDEN, "거래 당사자만 채팅할 수 있습니다."),  // R-121
	CHAT_CLOSED(HttpStatus.CONFLICT, "끝난 거래에는 메시지를 보낼 수 없습니다."),  // R-122
	CHAT_MESSAGE_INVALID(HttpStatus.BAD_REQUEST, "메시지는 1~1,000자로 입력해 주세요.");  // R-123

	private final HttpStatus status;
	private final String message;

	TradeErrorCode(HttpStatus status, String message) {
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
