package com.team5.auction.user.service;

import com.team5.auction.user.domain.User;

/**
 * 탈퇴 가능 여부 판단 (R-74, 계약서 9.1). 탈퇴 흐름(UserService)이 부른다. 구현: 포인트 담당
 * 묶인 포인트, 판매 중인 경매, 판매자로 진행 중인 거래 중 하나라도 있으면
 * WITHDRAW_LOCKED_POINT, WITHDRAW_ACTIVE_AUCTION, WITHDRAW_ONGOING_TRADE 예외
 */
public interface WithdrawalChecker {

    /** 잠근 User를 넘겨받는다 */
    void validateWithdrawable(User user);
}
