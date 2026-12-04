package com.team5.auction.trade.controller;

import com.team5.auction.common.response.ApiResponse;
import com.team5.auction.common.response.PageResponse;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.trade.domain.TradeStatus;
import com.team5.auction.trade.dto.AdminTradeResponse;
import com.team5.auction.trade.service.TradeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "운영자 - 거래")
@RestController
@RequestMapping("/api/admin/trades")
@RequiredArgsConstructor
public class AdminTradeController {

    private final TradeService tradeService;

    @Operation(summary = "거래 강제 취소", description = "관리자 전용. CONFIRMED, CANCELED 상태는 취소 불가")
    @PostMapping("/{id}/cancel")
    public ApiResponse<Void> cancelTrade (
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id
            ) {
        tradeService.cancelTradeById(user.id(), id);
        return ApiResponse.ok();
    }

    @Operation(summary = "운영자 거래 목록 조회", description = "status로 필터링, 페이징")
    @GetMapping
    public ApiResponse<PageResponse<AdminTradeResponse>> getTrades (
            @RequestParam(required = false)TradeStatus status,
            @PageableDefault(size = 20, sort = "tradedAt", direction = Sort.Direction.DESC) Pageable pageable
            ) {
        return ApiResponse.ok(PageResponse.from(tradeService.getAdminTrade(status, pageable)));
    }
}
