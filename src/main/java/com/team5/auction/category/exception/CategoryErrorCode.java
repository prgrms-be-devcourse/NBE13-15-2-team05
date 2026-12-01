package com.team5.auction.category.exception;

import org.springframework.http.HttpStatus;

import com.team5.auction.common.exception.ErrorCode;

public enum CategoryErrorCode implements ErrorCode {

	CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "카테고리를 찾을 수 없습니다."),
	CATEGORY_NAME_DUPLICATED(HttpStatus.CONFLICT, "이미 있는 카테고리 이름입니다."),
	CATEGORY_IN_USE(HttpStatus.CONFLICT, "경매가 등록된 카테고리는 삭제할 수 없습니다."),  // R-64

	// ---- 심화: 계층 (R-64, R-90, R-91, R-93) ----
	CATEGORY_NOT_LEAF(HttpStatus.BAD_REQUEST, "하위 카테고리가 있는 카테고리에는 경매를 등록할 수 없습니다."),  // R-91
	CATEGORY_DEPTH_EXCEEDED(HttpStatus.BAD_REQUEST, "카테고리는 2단계까지만 만들 수 있습니다."),  // R-90
	CATEGORY_HAS_AUCTIONS(HttpStatus.CONFLICT, "경매가 등록된 카테고리 아래에는 하위 카테고리를 만들 수 없습니다."),  // R-93
	CATEGORY_HAS_CHILDREN(HttpStatus.CONFLICT, "하위 카테고리가 있으면 삭제할 수 없습니다.");  // R-64

	private final HttpStatus status;
	private final String message;

	CategoryErrorCode(HttpStatus status, String message) {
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
