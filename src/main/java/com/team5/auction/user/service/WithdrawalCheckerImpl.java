package com.team5.auction.user.service;

import org.springframework.stereotype.Component;

import com.team5.auction.user.domain.User;

/** 탈퇴 가능 여부 판단 구현. 담당: 포인트 (계약서 9.1) */
@Component
public class WithdrawalCheckerImpl implements WithdrawalChecker {

    @Override
    public void validateWithdrawable(User user) {
        throw new UnsupportedOperationException("구현 예정 (계약서 9.1참고)");
    }
}
