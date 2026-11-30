package com.team5.auction.auction.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.team5.auction.user.domain.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.dto.AuctionListResponse;

public interface AuctionRepository extends JpaRepository<Auction, Long> {

	//경매 목록 조회
	@Query(value = """
		select new com.team5.auction.auction.dto.AuctionListResponse(
			a.id,
			a.title,
			(select i.url from AuctionImage i
			  where i.auction = a
			    and i.sortOrder = (select min(i2.sortOrder) from AuctionImage i2 where i2.auction = a)),
			c.name,
			a.currentPrice,
			a.buyNowPrice,
			a.bidCount,
			a.status,
			a.endAt)
		from Auction a
		join a.category c
		where a.status = :status
		  and (:categoryId is null or c.id = :categoryId)
		""",
		countQuery = """
		select count(a)
		from Auction a
		where a.status = :status
		  and (:categoryId is null or a.category.id = :categoryId)
		""")
	Page<AuctionListResponse> findAuctionList(
		@Param("categoryId") Long categoryId,
		@Param("status") AuctionStatus status,
		Pageable pageable);

	@Query(value = """
		select new com.team5.auction.auction.dto.AuctionListResponse(
			a.id,
			a.title,
			(select i.url from AuctionImage i
			  where i.auction = a
			    and i.sortOrder = (select min(i2.sortOrder) from AuctionImage i2 where i2.auction = a)),
			c.name,
			a.currentPrice,
			a.buyNowPrice,
			a.bidCount,
			a.status,
			a.endAt)
		from Auction a
		join a.category c
		where (:status is null or a.status = :status)
				and a.seller = :user
		""",
			countQuery = """
		select count(a)
		from Auction a
		where (:status is null or a.status = :status)
				and a.seller = :user
		""")
	Page<AuctionListResponse> findUserAuctionList(
			@Param("user") User user,
			@Param("status") AuctionStatus status,
			Pageable pageable);
	//경매 테이블과 이미지 테이블이 달라 락이 안거리는 문제 때문에 만든 기능
	@Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
	@Query("select a from Auction a where a.id = :id")
	Optional<Auction> findForEditById(@Param("id") Long id);

	/** 종료 대상 경매 id. 입찰은 now < endAt일 때만 받으므로(isOpenAt) endAt <= now면 마감된 것이다 (R-41) */
	@Query("select a.id from Auction a where a.status = :status and a.endAt <= :now order by a.endAt")
	List<Long> findIdsByStatusAndEndAtNotAfter(
			@Param("status") AuctionStatus status,
			@Param("now") LocalDateTime now);
}
