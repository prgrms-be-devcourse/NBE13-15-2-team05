package com.team5.auction.stats.exception;

import org.springframework.http.HttpStatus;

import com.team5.auction.common.exception.ErrorCode;

/** 운영자 통계 에러코드 (R-135) */
public enum StatsErrorCode implements ErrorCode {

	STATS_PERIOD_INVALID(HttpStatus.BAD_REQUEST, "기간을 확인해 주세요. 시작일은 종료일보다 늦을 수 없고 최대 1년입니다.");  // R-135

	private final HttpStatus status;
	private final String message;

	StatsErrorCode(HttpStatus status, String message) {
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
