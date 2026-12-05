package com.team5.auction.auction.controller;

import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.dto.AdminAuctionListResponse;
import com.team5.auction.common.response.PageResponse;
import com.team5.auction.common.security.LoginUser;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import com.team5.auction.auction.service.AuctionService;
import com.team5.auction.common.response.ApiResponse;

import lombok.RequiredArgsConstructor;

// /api/admin/** 는 SecurityConfig에서 ADMIN만 접근 가능
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminAuctionController {

	private final AuctionService auctionService;

	// 운영자 강제 취소 - ADMIN (입찰이 있어도 취소 가능)
	// 에러: AUCTION_NOT_FOUND, AUCTION_NOT_EDITABLE(진행 중이 아님)
	// 최고 입찰자가 있으면 pointService.unlockBid(...), AuctionCanceledEvent(byAdmin = true) 발행
	@PostMapping("/auctions/{auctionId}/cancel")
	public ApiResponse<Void> cancel(
			@AuthenticationPrincipal LoginUser loginUser,
			@PathVariable Long auctionId) {

		auctionService.adminCancel(loginUser.id(), auctionId);
		return ApiResponse.ok();
	}

	// 운영자 경매 검색
	// 유저 닉네임도 전송
	//탈퇴한 유저 닉네임 처리 완료
	@GetMapping("/auctions")
	public ApiResponse<PageResponse<AdminAuctionListResponse>> getAllAuctions(
			@RequestParam(required = false) AuctionStatus status,
			@RequestParam(required = false) String keyword,
			@PageableDefault(size = 20, sort = "endAt", direction = Sort.Direction.ASC) Pageable pageable){
		return ApiResponse.ok(PageResponse.from(auctionService.getAdminAuctions(status, keyword, pageable)));
	}
}
