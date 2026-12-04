package com.team5.auction.point.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team5.auction.common.response.ApiResponse;
import com.team5.auction.common.response.PageResponse;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.point.domain.BalanceHistoryType;
import com.team5.auction.point.dto.BalanceHistoryResponse;
import com.team5.auction.point.dto.BalanceResponse;
import com.team5.auction.point.dto.ChargeRequest;
import com.team5.auction.point.service.PointQueryService;
import com.team5.auction.point.service.PointService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "포인트")
@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class PointController {

    private final PointService pointService;
    private final PointQueryService pointQueryService;

    @Operation(summary = "포인트 충전(테스트용)", description = "1회 최대 100만 원. 0 이하이거나 상한을 넘으면 CHARGE_AMOUNT_INVALID (R-23)")
    @PostMapping("/charge")
    public ApiResponse<BalanceResponse> charge(@AuthenticationPrincipal LoginUser loginUser,
                                               @Valid @RequestBody ChargeRequest request) {
        pointService.charge(loginUser.id(), request.amount());
        return ApiResponse.ok(pointQueryService.getBalance(loginUser.id()));
    }

    @Operation(summary = "포인트 변동 내역", description = "최신순, 기본 20건씩 (R-22). type을 주면 그 유형만 (R-134). 없는 유형이면 400 INVALID_INPUT")
    @GetMapping("/balance-histories")
    public ApiResponse<PageResponse<BalanceHistoryResponse>> getBalanceHistories(
            @AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(required = false) BalanceHistoryType type,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return ApiResponse.ok(PageResponse.from(pointQueryService.getBalanceHistories(loginUser.id(), type, pageable)));
    }
}