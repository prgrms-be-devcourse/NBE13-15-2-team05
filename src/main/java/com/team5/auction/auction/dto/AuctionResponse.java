package com.team5.auction.auction.dto;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionImage;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.category.domain.Category;

import java.time.LocalDateTime;
import java.util.List;

public record AuctionResponse(
        Long id,
        String title,
        String description,
        CategoryInfo category,
        String sellerNickname,
        List<String> imageUrls,
        Long startPrice,
        Long currentPrice,
        Long buyNowPrice,
        Long minimumNextBid,
        int bidCount,
        AuctionStatus status,
        LocalDateTime startAt,
        LocalDateTime endAt,
        int extendCount,
        boolean mine
){
    public record CategoryInfo(Long id, String name) {

        public static CategoryInfo from(Category category) {
            return new CategoryInfo(category.getId(), category.getName());
        }
    }

    /**
     * @param minimumNextBid 다음 입찰 최소 금액 (입찰 단위 정책으로 서비스에서 계산)
     * @param mine           조회자가 판매자 본인인지 (비로그인이면 false)
     */
    public static AuctionResponse of(Auction auction, long minimumNextBid, boolean mine) {
        return new AuctionResponse(
                auction.getId(),
                auction.getTitle(),
                auction.getDescription(),
                CategoryInfo.from(auction.getCategory()),
                auction.getSeller().getNickname(),
                auction.getImages().stream()      // @OrderBy("sortOrder ASC")로 이미 정렬됨
                        .map(AuctionImage::getUrl)
                        .toList(),
                auction.getStartPrice(),
                auction.getCurrentPrice(),
                auction.getBuyNowPrice(),
                minimumNextBid,
                auction.getBidCount(),
                auction.getStatus(),
                auction.getStartAt(),
                auction.getEndAt(),
                auction.getExtendCount(),
                mine
        );
    }
}
