package com.team5.auction.user.service;

import org.springframework.stereotype.Component;

import com.team5.auction.auction.service.AuctionService;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.trade.service.TradeService;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;

import lombok.RequiredArgsConstructor;

/** 탈퇴 가능 여부 판단 구현. 담당: 포인트 (계약서 9.1) */
@Component
@RequiredArgsConstructor
public class WithdrawalCheckerImpl implements WithdrawalChecker {

    private final AuctionService auctionService;
    private final TradeService tradeService;

    @Override
    public void validateWithdrawable(User user) {
        if (user.getLockedBalance() > 0) {
            throw new BusinessException(UserErrorCode.WITHDRAW_LOCKED_POINT);  // R-74
        }
        if (auctionService.hasActiveAuctionAsSeller(user.getId())) {
            throw new BusinessException(UserErrorCode.WITHDRAW_ACTIVE_AUCTION);  // R-74
        }
        if (tradeService.hasOngoingTradeAsSeller(user.getId())) {
            throw new BusinessException(UserErrorCode.WITHDRAW_ONGOING_TRADE);  // R-74
        }
    }
}
