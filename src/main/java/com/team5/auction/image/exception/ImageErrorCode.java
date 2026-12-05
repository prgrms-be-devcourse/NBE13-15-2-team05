package com.team5.auction.image.exception;

import org.springframework.http.HttpStatus;

import com.team5.auction.common.exception.ErrorCode;

/** 이미지 업로드 에러코드 (R-80 ~ R-85) */
public enum ImageErrorCode implements ErrorCode {

	IMAGE_EMPTY(HttpStatus.BAD_REQUEST, "빈 파일은 올릴 수 없습니다."),
	IMAGE_TYPE_INVALID(HttpStatus.BAD_REQUEST, "jpg, png, webp 이미지만 올릴 수 있습니다."),  // R-81
	IMAGE_TOO_LARGE(HttpStatus.BAD_REQUEST, "이미지는 5MB까지 올릴 수 있습니다."),  // R-81
	IMAGE_NOT_OWNER(HttpStatus.FORBIDDEN, "본인이 올린 이미지만 경매에 붙일 수 있습니다."),  // R-83
	IMAGE_ALREADY_ATTACHED(HttpStatus.CONFLICT, "다른 경매에 붙어 있는 이미지입니다.");  // R-83

	private final HttpStatus status;
	private final String message;

	ImageErrorCode(HttpStatus status, String message) {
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
