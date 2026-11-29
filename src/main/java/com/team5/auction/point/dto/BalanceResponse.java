package com.team5.auction.point.dto;

import com.team5.auction.user.domain.User;

/** 잔액 응답. 충전 API가 돌려줍니다 */
public record BalanceResponse(long availableBalance, long lockedBalance) {

    public static BalanceResponse from(User user) {
        return new BalanceResponse(user.getAvailableBalance(), user.getLockedBalance());
    }
}