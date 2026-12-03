package com.team5.auction.bid.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team5.auction.bid.domain.AutoBidStatus;
import com.team5.auction.bid.dto.AutoBidResponse;
import com.team5.auction.bid.exception.BidErrorCode;
import com.team5.auction.bid.repository.AutoBidRepository;
import com.team5.auction.common.exception.BusinessException;

import lombok.RequiredArgsConstructor;

/** 자동입찰 걸기·조회·취소와 종료 정리 (R-100 ~ R-113). 대신 입찰 계산은 AutoBidProcessor가 한다 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AutoBidService {

	private final AutoBidRepository autoBidRepository;

	/** 가장 최근에 건 자동입찰 (R-100). 끝난 것도 상태와 함께 보여준다 */
	public AutoBidResponse getLatest(Long auctionId, Long userId) {
		return autoBidRepository.findFirstByAuctionIdAndBidderIdOrderByIdDesc(auctionId, userId)
			.map(autoBid -> AutoBidResponse.of(autoBid, null))
			.orElseThrow(() -> new BusinessException(BidErrorCode.AUTO_BID_NOT_FOUND));
	}

	/** 본인 취소 (R-110). 이미 한 입찰과 묶인 포인트는 그대로 남는다 */
	@Transactional
	public void cancel(Long auctionId, Long userId) {
		autoBidRepository.findFirstByAuctionIdAndBidderIdAndStatusOrderByIdDesc(auctionId, userId, AutoBidStatus.ACTIVE)
			.orElseThrow(() -> new BusinessException(BidErrorCode.AUTO_BID_NOT_FOUND))
			.cancel();
	}
}
