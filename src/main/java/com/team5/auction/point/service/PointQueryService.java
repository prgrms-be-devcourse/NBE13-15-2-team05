package com.team5.auction.point.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.point.domain.BalanceHistory;
import com.team5.auction.point.domain.BalanceHistoryType;
import com.team5.auction.point.dto.BalanceHistoryResponse;
import com.team5.auction.point.dto.BalanceResponse;
import com.team5.auction.point.repository.BalanceHistoryRepository;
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
    private final BalanceHistoryRepository balanceHistoryRepository;

    /** 내 잔액. 충전 API 응답에 씁니다 */
    public BalanceResponse getBalance(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(UserErrorCode.USER_NOT_FOUND));
        return BalanceResponse.from(user);
    }

    /** 내 포인트 변동 내역 (C4). type이 null이면 전체, 있으면 그 유형만 (R-134) */
    public Page<BalanceHistoryResponse> getBalanceHistories(Long userId, BalanceHistoryType type, Pageable pageable) {
        Page<BalanceHistory> histories = (type == null)
                ? balanceHistoryRepository.findByUserId(userId, pageable)
                : balanceHistoryRepository.findByUserIdAndType(userId, type, pageable);
        return histories.map(BalanceHistoryResponse::from);
    }
}