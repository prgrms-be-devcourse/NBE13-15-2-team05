package com.team5.auction.point.dto;

import jakarta.validation.constraints.NotNull;

/** 충전 요청. 금액 범위(1 ~ 100만)는 서비스에서 검사합니다 (R-23) */
public record ChargeRequest(
        @NotNull(message = "충전 금액을 입력해 주세요.")
        Long amount
) {
}