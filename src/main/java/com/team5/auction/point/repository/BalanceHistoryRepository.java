package com.team5.auction.point.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.team5.auction.point.domain.BalanceHistory;
import com.team5.auction.point.domain.BalanceHistoryType;

public interface BalanceHistoryRepository extends JpaRepository<BalanceHistory, Long> {

    /** 내 포인트 변동 내역. 정렬과 페이지는 pageable로 받습니다 */
    Page<BalanceHistory> findByUserId(Long userId, Pageable pageable);

    /** 내 포인트 변동 내역 중 한 유형만 (R-134) */
    Page<BalanceHistory> findByUserIdAndType(Long userId, BalanceHistoryType type, Pageable pageable);
}
