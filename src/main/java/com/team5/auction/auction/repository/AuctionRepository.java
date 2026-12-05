package com.team5.auction.auction.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.team5.auction.auction.dto.AdminAuctionListResponse;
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
		  and (:categoryId is null or c.id = :categoryId or c.parent.id = :categoryId)
		  and (:keyword is null or a.title like concat('%', :keyword, '%'))
		""",
		countQuery = """
		select count(a)
		from Auction a
		where a.status = :status
		  and (:categoryId is null or a.category.id = :categoryId or a.category.parent.id = :categoryId)
		  and (:keyword is null or a.title like concat('%', :keyword, '%'))
		""")
	/** 경매 목록. 대분류 id를 주면 그 아래 소분류 경매까지 나온다 (R-92) */
	Page<AuctionListResponse> findAuctionList(
		@Param("categoryId") Long categoryId,
		@Param("status") AuctionStatus status,
		@Param("keyword") String keyword,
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

	@Query(value = """
		select new com.team5.auction.auction.dto.AdminAuctionListResponse(
			a.id,
			a.title,
			a.seller,
			hb,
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
		left join a.highestBidder hb
		where (:status is null or a.status = :status)
			and (:keyword is null or a.title like concat('%', :keyword, '%'))
		""",
			countQuery = """
		select count(a)
		from Auction a
		where (:status is null or a.status = :status)
			and (:keyword is null or a.title like concat('%', :keyword, '%'))
		""")
	Page<AdminAuctionListResponse> findAdminAuctionList(
			@Param("status") AuctionStatus status,
			@Param("keyword") String keyword,
			Pageable pageable);

	/**
	 * 수정·취소용 조회. 커밋할 때 version을 무조건 올린다.
	 * 이미지(mappedBy 컬렉션)만 바꾸면 Auction 행이 바뀌지 않아 version이 그대로라서,
	 * 그사이 들어온 입찰과의 충돌(R-06, R-16)을 놓친다. 강제로 올려 한쪽만 성공하게 한다.
	 */
	@Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
	@Query("select a from Auction a where a.id = :id")
	Optional<Auction> findForEditById(@Param("id") Long id);

	/** 종료 대상 경매 id. 입찰은 now < endAt일 때만 받으므로(isOpenAt) endAt <= now면 마감된 것이다 (R-41) */
	@Query("select a.id from Auction a where a.status = :status and a.endAt <= :now order by a.endAt")
	List<Long> findIdsByStatusAndEndAtNotAfter(
			@Param("status") AuctionStatus status,
			@Param("now") LocalDateTime now);
	/** ID의 유저가 판매자인 경매의 status가 매개변수 status와 같은게 있다면 true 없다면 false**/
	boolean existsBySellerIdAndStatus(Long sellerId, AuctionStatus status);
}
