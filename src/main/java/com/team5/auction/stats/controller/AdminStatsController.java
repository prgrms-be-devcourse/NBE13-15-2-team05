package com.team5.auction.stats.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team5.auction.common.response.ApiResponse;
import com.team5.auction.stats.dto.AdminStatsResponse;
import com.team5.auction.stats.service.AdminStatsService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "운영자 - 통계")
@RestController
@RequestMapping("/api/admin/stats")
@RequiredArgsConstructor
public class AdminStatsController {

    private final AdminStatsService adminStatsService;

    @Operation(summary = "운영자 통계",
            description = "from~to(yyyy-MM-dd, 둘 다 포함) 기간 합계와 날짜별 값. 시작일이 종료일보다 늦거나 1년을 넘으면 STATS_PERIOD_INVALID (R-135)")
    @GetMapping
    public ApiResponse<AdminStatsResponse> getStats(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(adminStatsService.getStats(from, to));
    }
}
