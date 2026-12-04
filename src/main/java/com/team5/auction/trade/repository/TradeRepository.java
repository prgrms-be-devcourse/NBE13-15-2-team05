package com.team5.auction.trade.repository;

import com.team5.auction.trade.domain.TradeStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.team5.auction.trade.domain.Trade;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface TradeRepository extends JpaRepository<Trade, Long> {

    @EntityGraph(attributePaths = "auction")
    Page<Trade> findByBuyerId(Long buyerId, Pageable pageable);

    @EntityGraph(attributePaths = "auction")
    Page<Trade> findByBuyerIdAndStatus(Long buyerId, TradeStatus status, Pageable pageable);

    @EntityGraph(attributePaths = "auction")
    Page<Trade> findBySellerId(Long sellerId, Pageable pageable);

    @EntityGraph(attributePaths = "auction")
    Page<Trade> findBySellerIdAndStatus(Long sellerId, TradeStatus status, Pageable pageable);

    List<Trade> findByStatusAndShipDeadlineAtBefore(TradeStatus status, LocalDateTime now);

    List<Trade> findByStatusAndAutoConfirmAtBefore(TradeStatus status, LocalDateTime now);

    List<Trade> findByStatusAndAutoConfirmAtBeforeAndConfirmSoonNotifiedFalse(TradeStatus status, LocalDateTime now);

    @Query("select count(t) from Trade t where t.tradedAt >= :start and t.tradedAt < :end")
    long countTradedBetween(@Param("start") LocalDateTime start,  @Param("end") LocalDateTime end);

    @Query("select coalesce(sum(t.price), 0) from Trade t where t.tradedAt >= :start and t.tradedAt < :end")
    long sumPriceTradedBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Query("select coalesce(sum(t.feeAmount), 0) from Trade t where t.confirmedAt >= :start and t.confirmedAt < :end")
    long sumFeeConfirmedBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Query("select count(t) from Trade t where t.canceledAt >= :start and t.canceledAt < :end")
    long countCanceledBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    boolean existsBySeller_IdAndStatusIn(Long id, Collection<TradeStatus> statuses);

    @EntityGraph(attributePaths = {"auction", "buyer", "seller"})
    Page<Trade> findByStatus(TradeStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"auction", "buyer", "seller"})
    Page<Trade> findAllBy(Pageable pageable);


    Trade findTradeById(Long id);
}
