package com.team5.auction.bid.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.team5.auction.bid.dto.AutoBidRequest;
import com.team5.auction.bid.dto.AutoBidResponse;
import com.team5.auction.bid.service.AutoBidService;
import com.team5.auction.common.response.ApiResponse;
import com.team5.auction.common.security.LoginUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "자동입찰")
@RestController
@RequiredArgsConstructor
public class AutoBidController {

	private final AutoBidService autoBidService;

	@Operation(summary = "자동입찰 걸기",
		description = "R-100 ~ R-103. 최고 입찰자가 아니면 바로 한 번 입찰하고 그 결과를 bid로 준다. 동시 입찰 충돌 시 409 BID_CONFLICT")
	@PostMapping("/api/auctions/{auctionId}/auto-bid")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AutoBidResponse> register(
		@PathVariable Long auctionId,
		@Valid @RequestBody AutoBidRequest request,
		@AuthenticationPrincipal LoginUser loginUser
	) {
		return ApiResponse.ok(autoBidService.register(auctionId, loginUser.id(), request.maxAmount()));
	}

	@Operation(summary = "내 자동입찰 조회", description = "가장 최근에 건 것. 끝난 것도 상태와 함께 준다 (R-100)")
	@GetMapping("/api/auctions/{auctionId}/auto-bid")
	public ApiResponse<AutoBidResponse> getLatest(
		@PathVariable Long auctionId,
		@AuthenticationPrincipal LoginUser loginUser
	) {
		return ApiResponse.ok(autoBidService.getLatest(auctionId, loginUser.id()));
	}

	@Operation(summary = "자동입찰 취소", description = "ACTIVE인 것만. 이미 한 입찰은 남는다 (R-110)")
	@DeleteMapping("/api/auctions/{auctionId}/auto-bid")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void cancel(
		@PathVariable Long auctionId,
		@AuthenticationPrincipal LoginUser loginUser
	) {
		autoBidService.cancel(auctionId, loginUser.id());
	}
}
