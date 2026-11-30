package com.team5.auction.point.dto;

import java.time.LocalDateTime;

import com.team5.auction.common.entity.RefType;
import com.team5.auction.point.domain.BalanceHistory;
import com.team5.auction.point.domain.BalanceHistoryType;

/** 포인트 변동 내역 한 건. 변동 내역 조회 API가 돌려줍니다 */
public record BalanceHistoryResponse(Long id, BalanceHistoryType type, long amount,
                                     long availableAfter, long lockedAfter,
                                     RefType refType, Long refId, LocalDateTime createdAt) {

    public static BalanceHistoryResponse from(BalanceHistory history) {
        return new BalanceHistoryResponse(history.getId(), history.getType(), history.getAmount(),
                history.getAvailableAfter(), history.getLockedAfter(),
                history.getRefType(), history.getRefId(), history.getCreatedAt());
    }
}
