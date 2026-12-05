package com.team5.auction.auction.service;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionImage;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.dto.AdminAuctionListResponse;
import com.team5.auction.auction.dto.AuctionCreateRequest;
import com.team5.auction.auction.dto.AuctionListResponse;
import com.team5.auction.auction.dto.AuctionResponse;
import com.team5.auction.auction.dto.AuctionUpdateRequest;
import com.team5.auction.auction.event.AuctionCanceledEvent;
import com.team5.auction.auction.event.AuctionFailedEvent;
import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.auction.repository.AuctionRepository;
import com.team5.auction.bid.service.BidUnitPolicy;
import com.team5.auction.category.domain.Category;
import com.team5.auction.category.service.CategoryService;
import com.team5.auction.common.config.AuctionPolicyProperties;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.image.service.ImageService;
import com.team5.auction.point.service.PointService;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.trade.service.TradeService;
import com.team5.auction.user.domain.Role;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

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
    private static final int MIN_KEYWORD_LENGTH = 2;   // R-130
    private static final int MAX_KEYWORD_LENGTH = 50;

    private final Clock clock;

    // 마감 연장 정책 (R-05). application.yml의 auction.extension 값을 앱 시작 시 바인딩해 둔 것.
    // 등록 시점 값을 경매에 복사해 두므로, 나중에 yml을 바꿔도 이미 등록된 경매는 영향받지 않는다.
    private final AuctionPolicyProperties policyProperties;

    private final AuctionRepository auctionRepository;
    private final UserRepository userRepository;
    private final CategoryService categoryService;

    // 입찰 단위 정책 (R-13). 상세조회의 minimumNextBid 계산용
    private final BidUnitPolicy bidUnitPolicy;

    // 취소 이벤트 발행용. 알림 모듈이 커밋 후에 받는다 (docs/모듈_계약서.md)
    private final ApplicationEventPublisher eventPublisher;

    private final PointService pointService;

    // 낙찰 시 거래 생성용 (R-42)
    private final TradeService tradeService;

    // 업로드 이미지 확인·연결 (R-83)
    private final ImageService imageService;


    @Transactional
    public Auction create(Long userId, AuctionCreateRequest request) {
        // 요청값만으로 판단할 수 있는 규칙은 DB 조회 전에 검사한다.
        validatePeriod(request.durationDays());
        validatePrices(request.startPrice(), request.buyNowPrice());
        validateImages(request.imageUrls());

        User seller = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(UserErrorCode.USER_NOT_FOUND));
        if(seller.isWithdrawn()){       //탈퇴한 유저 검증
            throw new BusinessException(UserErrorCode.USER_WITHDRAWN);
        }
        //카테고리 자식 유무 검증
        Category category = categoryService.getLeafOrThrow(request.categoryId());   // 대분류(하위가 있는 카테고리)에는 등록 불가 (R-91)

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

        Auction saved = auctionRepository.save(auction);
        // 경매 id가 있어야 붙일 수 있어서 저장 뒤에 한다. 여기서 실패하면 트랜잭션째 롤백된다
        imageService.attachToAuction(userId, saved.getId(), imageUrls);
        return saved;
    }

    //경매 목록 조회
    public Page<AuctionListResponse> getAuctions(Long categoryId, AuctionStatus status, String keyword, Pageable pageable) {
        String normalized = normalizeKeyword(keyword);
        validateKeywordLength(normalized);
        return auctionRepository.findAuctionList(categoryId, status, normalized, pageable);
    }

    //관리자용 경매 목록 조회 (상태가 null이면 전체 상태, R-131)
    public Page<AdminAuctionListResponse> getAdminAuctions(AuctionStatus status, String keyword, Pageable pageable) {
        return auctionRepository.findAdminAuctionList(status, normalizeKeyword(keyword), pageable);
    }

    /** 검색어 앞뒤 공백을 지운다. 비어 있으면 null을 돌려줘 키워드 조건 없이 조회하게 한다 */
    private String normalizeKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.strip();
    }

    /** 검색어는 2~50자 (R-130). null(검색어 없음)은 통과 */
    private void validateKeywordLength(String keyword) {
        if (keyword != null && (keyword.length() < MIN_KEYWORD_LENGTH || keyword.length() > MAX_KEYWORD_LENGTH)) {
            throw new BusinessException(AuctionErrorCode.SEARCH_KEYWORD_INVALID);
        }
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
        if(auction.getSeller().isWithdrawn()){       //탈퇴한 유저 검증
            throw new BusinessException(UserErrorCode.USER_WITHDRAWN);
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
            //카테고리 자식 유무 검사
            category = categoryService.getLeafOrThrow(request.categoryId());
        }

        if (request.imageUrls() != null) {
            // 새 목록을 먼저 확인·연결하고(R-83), 빠진 이미지는 뗀다(R-84)
            imageService.attachToAuction(userId, auctionId, request.imageUrls());
            Set<String> removed = auction.getImages().stream()
                    .map(AuctionImage::getUrl)
                    .collect(Collectors.toCollection(HashSet::new));
            request.imageUrls().forEach(removed::remove);
            imageService.detachFromAuction(auctionId, removed);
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
        requireNotEnded(auction);

        auction.cancel();

        // 판매자 본인 취소는 알림이 없지만 계약대로 발행한다. 입찰 0건이라 최고 입찰자는 항상 없다
        eventPublisher.publishEvent(new AuctionCanceledEvent(
                auction.getId(), auction.getTitle(), userId, null, false));
    }

    @Transactional
    public void adminCancel(Long userId, Long auctionId){
        Auction auction = auctionRepository.findById(auctionId)
                .orElseThrow(() -> new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND));

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(UserErrorCode.USER_NOT_FOUND));
        if (user.getRole() != Role.ADMIN) {
            throw new BusinessException(AuctionErrorCode.AUCTION_NOT_OWNER);
        }
        requireNotEnded(auction);
        User highestbidderid = auction.getHighestBidder();
        long currentPrice = auction.getCurrentPrice();
        auction.cancel();
        auctionRepository.flush();   // 경매 먼저 반영해서 버전 충돌을 여기서 확인
        if(highestbidderid != null){
            pointService.unlockBid(auctionId, highestbidderid.getId(), currentPrice);
        }


        eventPublisher.publishEvent(new AuctionCanceledEvent(
                auction.getId(), auction.getTitle(), auction.getSeller().getId(), highestbidderid != null? highestbidderid.getId() : null, true));
    }

    /** 마감 시각이 지난 진행 중 경매 id. 스케줄러가 한 건씩 close(id)를 부른다 */
    public List<Long> findIdsToClose() {
        return auctionRepository.findIdsByStatusAndEndAtNotAfter(AuctionStatus.ACTIVE, LocalDateTime.now(clock));
    }

    /**
     * 경매 종료 (R-41, R-42). 스케줄러가 한 건씩 부르므로 경매마다 별도 트랜잭션이다.
     * 입찰이 있으면 SOLD로 바꾸고 최고 입찰자와 거래를 만든다. 묶여 있던 구매자 포인트는 그대로 에스크로로 남는다.
     * 입찰이 없으면 FAILED로 바꾸고 AuctionFailedEvent를 발행한다 (판매자에게 유찰 알림).
     */
    @Transactional
    public void close(Long auctionId) {
        Auction auction = auctionRepository.findById(auctionId)
                .orElseThrow(() -> new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND));

        // 조회한 뒤 그사이 즉시구매·취소됐거나, 마감 직전 입찰로 연장됐으면(R-30) 이번에는 건너뛴다
        if (auction.isOpenAt(LocalDateTime.now(clock)) || auction.getStatus() != AuctionStatus.ACTIVE) {
            return;
        }

        auction.close();
        // 입찰과 같은 순서로 경매를 먼저 반영해, 마감 직전 입찰과 겹치면 거래를 만들기 전에 version 충돌로 끝낸다 (R-16).
        // 충돌한 경매는 ACTIVE로 남아 다음 실행 때 다시 처리된다
        auctionRepository.flush();

        if (auction.getStatus() == AuctionStatus.SOLD) {
            tradeService.createTrade(auction, auction.getHighestBidder(), TradeType.BID_WIN, auction.getCurrentPrice());
        } else {
            eventPublisher.publishEvent(new AuctionFailedEvent(
                    auction.getId(), auction.getTitle(), auction.getSeller().getId()));
        }
    }

    /**
     * 마감 시각이 지난 경매는 취소할 수 없다. 상태는 아직 ACTIVE여도 스케줄러가 SOLD·FAILED로 끝내야 할 경매다.
     * (팀 결정: 스케줄러가 돌기 전 최대 1분 사이에 낙찰될 경매가 취소되는 것을 막는다)
     */
    private void requireNotEnded(Auction auction) {
        if (!auction.getEndAt().isAfter(LocalDateTime.now(clock))) {
            throw new BusinessException(AuctionErrorCode.AUCTION_NOT_EDITABLE);
        }
    }

    /** 탈퇴 판단용(R-74). 판매 중(ACTIVE)인 경매가 있으면 true */
    public boolean hasActiveAuctionAsSeller(Long userId) {
        return auctionRepository.existsBySellerIdAndStatus(userId, AuctionStatus.ACTIVE);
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