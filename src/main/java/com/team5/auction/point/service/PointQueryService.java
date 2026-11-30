package com.team5.auction.point.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.point.dto.BalanceResponse;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/** 포인트 조회 전용. 잔액을 바꾸지 않습니다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PointQueryService {

    private final UserRepository userRepository;

    /** 내 잔액. 충전 API 응답에 씁니다 */
    public BalanceResponse getBalance(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(UserErrorCode.USER_NOT_FOUND));
        return BalanceResponse.from(user);
    }
}