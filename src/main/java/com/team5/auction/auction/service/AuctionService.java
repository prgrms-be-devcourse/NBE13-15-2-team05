package com.team5.auction.auction.service;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.dto.AuctionCreateRequest;
import com.team5.auction.auction.dto.AuctionListResponse;
import com.team5.auction.auction.dto.AuctionResponse;
import com.team5.auction.auction.dto.AuctionUpdateRequest;
import com.team5.auction.auction.event.AuctionCanceledEvent;
import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.auction.repository.AuctionRepository;
import com.team5.auction.bid.service.BidUnitPolicy;
import com.team5.auction.category.domain.Category;
import com.team5.auction.category.exception.CategoryErrorCode;
import com.team5.auction.category.repository.CategoryRepository;
import com.team5.auction.common.config.AuctionPolicyProperties;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuctionService {

    // 등록 규칙 (docs/프로젝트_기술서.md R-02, R-08, R-09)
    private static final int MIN_DURATION_DAYS = 1;
    private static final int MAX_DURATION_DAYS = 14;
    private static final long MIN_PRICE = 1_000L;
    private static final long PRICE_UNIT = 100L;
    private static final int MIN_IMAGE_COUNT = 1;
    private static final int MAX_IMAGE_COUNT = 10;

    private final Clock clock;

    // 마감 연장 정책 (R-05). application.yml의 auction.extension 값을 앱 시작 시 바인딩해 둔 것.
    // 등록 시점 값을 경매에 복사해 두므로, 나중에 yml을 바꿔도 이미 등록된 경매는 영향받지 않는다.
    private final AuctionPolicyProperties policyProperties;

    private final AuctionRepository auctionRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;

    // 입찰 단위 정책 (R-13). 상세조회의 minimumNextBid 계산용
    private final BidUnitPolicy bidUnitPolicy;

    // 취소 이벤트 발행용. 알림 모듈이 커밋 후에 받는다 (docs/모듈_계약서.md)
    private final ApplicationEventPublisher eventPublisher;


    @Transactional
    public Auction create(Long userId, AuctionCreateRequest request) {
        // 요청값만으로 판단할 수 있는 규칙은 DB 조회 전에 검사한다.
        validatePeriod(request.durationDays());
        validatePrices(request.startPrice(), request.buyNowPrice());
        validateImages(request.imageUrls());

        User seller = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(UserErrorCode.USER_NOT_FOUND));
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND));

        LocalDateTime startAt = LocalDateTime.now(clock);
        AuctionPolicyProperties.Extension extension = policyProperties.extension();

        Auction auction = Auction.builder()
                .seller(seller)
                .category(category)
                .title(request.title())
                .description(request.description())
                .startPrice(request.startPrice())
                .buyNowPrice(request.buyNowPrice())
                .startAt(startAt)
                .durationDays(request.durationDays())
                .extendEnabled(extension.enabled())
                .extendTriggerMinutes(extension.triggerMinutes())
                .extendMinutes(extension.extendMinutes())
                .build();

        List<String> imageUrls = request.imageUrls();   // validateImages에서 null·빈 리스트는 이미 걸러짐
        for (int i = 0; i < imageUrls.size(); i++) {
            auction.addImage(imageUrls.get(i), i);
        }

        return auctionRepository.save(auction);
    }

    //경매 목록 조회
    public Page<AuctionListResponse> getAuctions(Long categoryId, AuctionStatus status, Pageable pageable) {
        return auctionRepository.findAuctionList(categoryId, status, pageable);
    }

    //유저 경매 목록 조회
    public Page<AuctionListResponse> getUserAuctions(Long userId, AuctionStatus status, Pageable pageable) {

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(UserErrorCode.USER_NOT_FOUND));

        return auctionRepository.findUserAuctionList(user, status, pageable);
    }

    //경매 상세조회
    // viewerId: 비로그인이면 null → mine = false
    public AuctionResponse getAuctionDetail(Long auctionId, Long viewerId) {

        Auction auction = auctionRepository.findById(auctionId)
                .orElseThrow(() -> new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND));

        long minimumNextBid = auction.minimumBid(bidUnitPolicy.unitFor(auction.getCurrentPrice()));
        boolean mine = auction.isSeller(viewerId);   // null이면 false

        return AuctionResponse.of(auction, minimumNextBid, mine);
    }

    //경매 수정 - 판매자 본인 + 입찰 0건인 진행 중 경매만 (R-06)
    // 보낸 필드만 수정하고, 가격 규칙은 기존 값과 합친 최종 값으로 검사한다.
    @Transactional
    public AuctionResponse update(Long userId, Long auctionId, AuctionUpdateRequest request) {

        Auction auction = auctionRepository.findForEditById(auctionId)
                .orElseThrow(() -> new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND));

        if (!auction.isSeller(userId)) {
            throw new BusinessException(AuctionErrorCode.AUCTION_NOT_OWNER);
        }
        if (!auction.isEditable()) {
            throw new BusinessException(AuctionErrorCode.AUCTION_NOT_EDITABLE);
        }

        // 시작가만 바꿔도 기존 즉시구매가보다 작아야 하므로 합친 값으로 검사 (R-03, R-08)
        long startPrice = request.startPrice() != null ? request.startPrice() : auction.getStartPrice();
        Long buyNowPrice = request.buyNowPrice() != null ? request.buyNowPrice() : auction.getBuyNowPrice();
        validatePrices(startPrice, buyNowPrice);

        if (request.imageUrls() != null) {
            validateImages(request.imageUrls());
        }
        //카테고리 검증 코드
        Category category = null;
        if (request.categoryId() != null) {
            category = categoryRepository.findById(request.categoryId())
                    .orElseThrow(() -> new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND));
        }

        auction.update(category, request.title(), request.description(), request.startPrice(), request.buyNowPrice());
        if (request.imageUrls() != null) {
            auction.replaceImages(request.imageUrls());     //이미지 교체 코드(기존 이미지 전부 교체)
        }

        long minimumNextBid = auction.minimumBid(bidUnitPolicy.unitFor(auction.getCurrentPrice()));
        return AuctionResponse.of(auction, minimumNextBid, true);   // 판매자 본인만 수정하므로 mine = true
    }

    @Transactional
    public void cancel(Long userId, Long auctionId){
        Auction auction = auctionRepository.findForEditById(auctionId)
                .orElseThrow(() -> new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND));

        if (!auction.isSeller(userId)) {
            throw new BusinessException(AuctionErrorCode.AUCTION_NOT_OWNER);
        }
        if (!auction.isEditable()) {
            throw new BusinessException(AuctionErrorCode.AUCTION_NOT_EDITABLE);
        }

        auction.cancel();

        // 판매자 본인 취소는 알림이 없지만 계약대로 발행한다. 입찰 0건이라 최고 입찰자는 항상 없다
        eventPublisher.publishEvent(new AuctionCanceledEvent(
                auction.getId(), auction.getTitle(), userId, null, false));
    }

    // 경매 기간 검증
    private void validatePeriod(int durationDays) {
        if (durationDays < MIN_DURATION_DAYS || durationDays > MAX_DURATION_DAYS) {
            throw new BusinessException(AuctionErrorCode.AUCTION_PERIOD_INVALID);
        }
    }

    // 가격 검증 메서드
    private void validatePrices(long startPrice, Long buyNowPrice) {
        validatePriceUnit(startPrice);
        if (buyNowPrice == null) {          // 즉시구매가는 선택값
            return;
        }
        validatePriceUnit(buyNowPrice);     // 최소 1,000원
        if (startPrice >= buyNowPrice) {    //즉시구매가가 시작가보다 큰가
            throw new BusinessException(AuctionErrorCode.BUY_NOW_PRICE_INVALID);
        }
    }

    // 100원 단위, 최소 1,000원 (R-08)
    private void validatePriceUnit(long price) {
        if (price < MIN_PRICE || price % PRICE_UNIT != 0) {
            throw new BusinessException(AuctionErrorCode.PRICE_UNIT_INVALID);
        }
    }

    // 이미지 1장 이상 10장 이하 (R-09)
    private void validateImages(List<String> imageUrls) {
        if (imageUrls == null || imageUrls.size() < MIN_IMAGE_COUNT || imageUrls.size() > MAX_IMAGE_COUNT) {
            throw new BusinessException(AuctionErrorCode.IMAGE_COUNT_INVALID);
        }
    }
}