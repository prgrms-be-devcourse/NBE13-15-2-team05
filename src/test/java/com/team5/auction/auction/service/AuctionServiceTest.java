package com.team5.auction.auction.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionImage;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.dto.AdminAuctionListResponse;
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
import com.team5.auction.category.service.CategoryService;
import com.team5.auction.common.config.AuctionPolicyProperties;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.exception.ErrorCode;
import com.team5.auction.image.exception.ImageErrorCode;
import com.team5.auction.image.service.ImageService;
import com.team5.auction.auction.event.AuctionFailedEvent;
import com.team5.auction.point.service.PointService;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.trade.service.TradeService;
import com.team5.auction.user.domain.Role;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.repository.UserRepository;

/** 경매 등록 서비스. 저장소는 Mockito로 대신하고, 시간은 Clock.fixed로 고정합니다. DB 없이 돕니다. */
@ExtendWith(MockitoExtension.class)
class AuctionServiceTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 25, 10, 0);
	private static final List<String> ONE_IMAGE = List.of("https://example.com/a.jpg");

	@Mock
	private AuctionRepository auctionRepository;
	@Mock
	private UserRepository userRepository;
	@Mock
	private CategoryService categoryService;
	@Mock
	private User seller;
	@Mock
	private Category category;
	@Mock
	private BidUnitPolicy bidUnitPolicy;
	@Mock
	private ApplicationEventPublisher eventPublisher;
	@Mock
	private PointService pointService;
	@Mock
	private TradeService tradeService;
	@Mock
	private ImageService imageService;

	private AuctionService auctionService;

	@BeforeEach
	void setUp() {
		Clock fixedClock = Clock.fixed(ZonedDateTime.of(NOW, ZONE).toInstant(), ZONE);
		auctionService = new AuctionService(fixedClock, policy(true, 30, 60),
			auctionRepository, userRepository, categoryService, bidUnitPolicy, eventPublisher, pointService, tradeService, imageService);
	}

	@Test
	void 경매를_등록하면_입력값과_현재시각으로_저장된다() {
		givenSellerAndCategoryExist();

		Auction saved = auctionService.create(1L, request(7, List.of("https://example.com/a.jpg")));

		assertThat(saved.getSeller()).isSameAs(seller);
		assertThat(saved.getCategory()).isSameAs(category);
		assertThat(saved.getTitle()).isEqualTo("맥북 프로");
		assertThat(saved.getStartPrice()).isEqualTo(10_000L);
		assertThat(saved.getCurrentPrice()).isEqualTo(10_000L);
		assertThat(saved.getStartAt()).isEqualTo(NOW);
		assertThat(saved.getEndAt()).isEqualTo(NOW.plusDays(7));
		then(auctionRepository).should().save(saved);
	}

	@Test
	void yml의_연장_설정값을_경매에_복사한다() {
		givenSellerAndCategoryExist();

		Auction saved = auctionService.create(1L, request(7, List.of("https://example.com/a.jpg")));

		assertThat(saved.isExtendEnabled()).isTrue();
		assertThat(saved.getExtendTriggerMinutes()).isEqualTo(30);
		assertThat(saved.getExtendMinutes()).isEqualTo(60);
	}

	@Test
	void 등록_후_설정값이_바뀌어도_이미_등록된_경매의_값은_그대로다() {
		givenSellerAndCategoryExist();
		Auction before = auctionService.create(1L, request(7, List.of("https://example.com/a.jpg")));

		AuctionService changedPolicyService = new AuctionService(Clock.system(ZONE), policy(false, 10, 5),
			auctionRepository, userRepository, categoryService, bidUnitPolicy, eventPublisher, pointService, tradeService, imageService);
		Auction after = changedPolicyService.create(1L, request(7, List.of("https://example.com/a.jpg")));

		assertThat(before.isExtendEnabled()).isTrue();
		assertThat(before.getExtendTriggerMinutes()).isEqualTo(30);
		assertThat(before.getExtendMinutes()).isEqualTo(60);
		assertThat(after.isExtendEnabled()).isFalse();
		assertThat(after.getExtendMinutes()).isEqualTo(5);
	}

	@Test
	void 이미지는_요청_순서대로_0부터_순번이_매겨진다() {
		givenSellerAndCategoryExist();

		Auction saved = auctionService.create(1L, request(7, List.of(
			"https://example.com/a.jpg",
			"https://example.com/b.jpg",
			"https://example.com/c.jpg")));

		assertThat(saved.getImages())
			.extracting(AuctionImage::getUrl, AuctionImage::getSortOrder)
			.containsExactly(
				tuple("https://example.com/a.jpg", 0),
				tuple("https://example.com/b.jpg", 1),
				tuple("https://example.com/c.jpg", 2));
	}

	@Test
	void 회원이_없으면_예외가_나고_저장하지_않는다() {
		given(userRepository.findById(1L)).willReturn(Optional.empty());

		assertErrorCode(() -> auctionService.create(1L, request(7, List.of("https://example.com/a.jpg"))),
			UserErrorCode.USER_NOT_FOUND);
		then(auctionRepository).should(never()).save(any());
	}

	@Test
	void 카테고리가_없으면_예외가_나고_저장하지_않는다() {
		given(userRepository.findById(1L)).willReturn(Optional.of(seller));
		given(categoryService.getLeafOrThrow(10L))
			.willThrow(new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND));

		assertErrorCode(() -> auctionService.create(1L, request(7, List.of("https://example.com/a.jpg"))),
			CategoryErrorCode.CATEGORY_NOT_FOUND);
		then(auctionRepository).should(never()).save(any());
	}

	@Test
	void 대분류로_등록하면_CATEGORY_NOT_LEAF이고_저장하지_않는다() {   // R-91
		given(userRepository.findById(1L)).willReturn(Optional.of(seller));
		given(categoryService.getLeafOrThrow(10L))
			.willThrow(new BusinessException(CategoryErrorCode.CATEGORY_NOT_LEAF));

		assertErrorCode(() -> auctionService.create(1L, request(7, ONE_IMAGE)),
			CategoryErrorCode.CATEGORY_NOT_LEAF);
		then(auctionRepository).should(never()).save(any());
	}

	@Test
	void 탈퇴한_회원이_등록하면_USER_WITHDRAWN이고_저장하지_않는다() {   // R-78
		given(userRepository.findById(1L)).willReturn(Optional.of(seller));
		given(seller.isWithdrawn()).willReturn(true);

		assertErrorCode(() -> auctionService.create(1L, request(7, ONE_IMAGE)),
			UserErrorCode.USER_WITHDRAWN);
		then(categoryService).shouldHaveNoInteractions();
		then(auctionRepository).should(never()).save(any());
	}

	// ---- 등록 검증 (R-02, R-03, R-08, R-09) ----

	@ParameterizedTest
	@ValueSource(ints = {0, 15})
	void 기간이_1일_미만이거나_14일을_넘으면_AUCTION_PERIOD_INVALID(int durationDays) {
		assertErrorCode(() -> auctionService.create(1L, request(durationDays, ONE_IMAGE)),
			AuctionErrorCode.AUCTION_PERIOD_INVALID);
		then(userRepository).shouldHaveNoInteractions();
	}

	@ParameterizedTest
	@ValueSource(ints = {1, 14})
	void 기간이_1일이나_14일이면_등록된다(int durationDays) {
		givenSellerAndCategoryExist();

		Auction saved = auctionService.create(1L, request(durationDays, ONE_IMAGE));

		assertThat(saved.getEndAt()).isEqualTo(NOW.plusDays(durationDays));
	}

	@ParameterizedTest
	@ValueSource(longs = {900L, 1_050L})
	void 시작가가_1000원_미만이거나_100원_단위가_아니면_PRICE_UNIT_INVALID(long startPrice) {
		assertErrorCode(() -> auctionService.create(1L, priceRequest(startPrice, null)),
			AuctionErrorCode.PRICE_UNIT_INVALID);
	}

	@ParameterizedTest
	@ValueSource(longs = {0L, 900L, 20_050L})
	void 즉시구매가가_1000원_미만이거나_100원_단위가_아니면_PRICE_UNIT_INVALID(long buyNowPrice) {
		assertErrorCode(() -> auctionService.create(1L, priceRequest(10_000L, buyNowPrice)),
			AuctionErrorCode.PRICE_UNIT_INVALID);
	}

	@ParameterizedTest
	@ValueSource(longs = {5_000L, 10_000L})
	void 즉시구매가가_시작가보다_작거나_같으면_BUY_NOW_PRICE_INVALID(long buyNowPrice) {
		assertErrorCode(() -> auctionService.create(1L, priceRequest(10_000L, buyNowPrice)),
			AuctionErrorCode.BUY_NOW_PRICE_INVALID);
	}

	@Test
	void 즉시구매가가_없으면_가격_비교없이_등록된다() {
		givenSellerAndCategoryExist();

		Auction saved = auctionService.create(1L, priceRequest(1_000L, null));

		assertThat(saved.getStartPrice()).isEqualTo(1_000L);
		assertThat(saved.getBuyNowPrice()).isNull();
	}

	@Test
	void 이미지가_없으면_IMAGE_COUNT_INVALID() {
		assertErrorCode(() -> auctionService.create(1L, request(7, null)),
			AuctionErrorCode.IMAGE_COUNT_INVALID);
		assertErrorCode(() -> auctionService.create(1L, request(7, List.of())),
			AuctionErrorCode.IMAGE_COUNT_INVALID);
	}

	@Test
	void 이미지가_10장을_넘으면_IMAGE_COUNT_INVALID() {
		List<String> elevenImages = Collections.nCopies(11, "https://example.com/a.jpg");

		assertErrorCode(() -> auctionService.create(1L, request(7, elevenImages)),
			AuctionErrorCode.IMAGE_COUNT_INVALID);
	}

	@Test
	void 이미지가_10장이면_등록된다() {
		givenSellerAndCategoryExist();

		Auction saved = auctionService.create(1L, request(7, Collections.nCopies(10, "https://example.com/a.jpg")));

		assertThat(saved.getImages()).hasSize(10);
	}

	// ===== 경매 목록 (키워드) =====

	@Test
	void 목록_조회시_키워드의_앞뒤_공백을_지우고_넘긴다() {
		PageRequest pageable = PageRequest.of(0, 20);
		given(auctionRepository.findAuctionList(any(), any(), any(), any())).willReturn(Page.empty());

		auctionService.getAuctions(1L, AuctionStatus.ACTIVE, "  맥북 프로  ", pageable);

		then(auctionRepository).should().findAuctionList(1L, AuctionStatus.ACTIVE, "맥북 프로", pageable);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   ", "\t"})
	void 목록_조회시_키워드가_비어_있으면_null로_넘긴다(String keyword) {
		PageRequest pageable = PageRequest.of(0, 20);
		given(auctionRepository.findAuctionList(any(), any(), any(), any())).willReturn(Page.empty());

		auctionService.getAuctions(null, AuctionStatus.ACTIVE, keyword, pageable);

		then(auctionRepository).should().findAuctionList(null, AuctionStatus.ACTIVE, null, pageable);
	}

	@Test
	void 목록_조회시_키워드가_null이어도_예외없이_조회한다() {
		PageRequest pageable = PageRequest.of(0, 20);
		Page<AuctionListResponse> expected = new PageImpl<>(List.of());
		given(auctionRepository.findAuctionList(null, AuctionStatus.ACTIVE, null, pageable)).willReturn(expected);

		Page<AuctionListResponse> result = auctionService.getAuctions(null, AuctionStatus.ACTIVE, null, pageable);

		assertThat(result).isSameAs(expected);
	}

	// ===== 검색어 길이 (R-130: 2~50자) =====

	@ParameterizedTest
	@ValueSource(ints = {2, 50})
	void 검색어가_2자_이상_50자_이하면_조회한다(int length) {
		PageRequest pageable = PageRequest.of(0, 20);
		String keyword = "가".repeat(length);
		given(auctionRepository.findAuctionList(any(), any(), any(), any())).willReturn(Page.empty());

		auctionService.getAuctions(null, AuctionStatus.ACTIVE, keyword, pageable);

		then(auctionRepository).should().findAuctionList(null, AuctionStatus.ACTIVE, keyword, pageable);
	}

	@ParameterizedTest
	@ValueSource(ints = {1, 51})
	void 검색어가_2자_미만이거나_50자를_넘으면_SEARCH_KEYWORD_INVALID이고_조회하지_않는다(int length) {
		String keyword = "가".repeat(length);

		assertErrorCode(() -> auctionService.getAuctions(null, AuctionStatus.ACTIVE, keyword, PageRequest.of(0, 20)),
			AuctionErrorCode.SEARCH_KEYWORD_INVALID);
		then(auctionRepository).should(never()).findAuctionList(any(), any(), any(), any());
	}

	@Test
	void 검색어_길이는_앞뒤_공백을_지운_뒤에_센다() {
		// 공백 포함 5자지만 공백을 지우면 1자
		assertErrorCode(() -> auctionService.getAuctions(null, AuctionStatus.ACTIVE, "  맥  ", PageRequest.of(0, 20)),
			AuctionErrorCode.SEARCH_KEYWORD_INVALID);
		then(auctionRepository).should(never()).findAuctionList(any(), any(), any(), any());
	}

	@Test
	void 운영자_목록은_검색어_길이를_제한하지_않는다() {
		// R-130의 SEARCH_KEYWORD_INVALID는 일반 목록(/api/auctions)에만 정의돼 있다
		PageRequest pageable = PageRequest.of(0, 20);
		given(auctionRepository.findAdminAuctionList(any(), any(), any())).willReturn(Page.empty());

		auctionService.getAdminAuctions(null, "맥", pageable);

		then(auctionRepository).should().findAdminAuctionList(null, "맥", pageable);
	}

	// ===== 운영자 경매 목록 (R-131) =====

	@Test
	void 운영자_목록은_상태가_null이면_그대로_null로_넘겨_전체를_조회한다() {
		PageRequest pageable = PageRequest.of(0, 20);
		Page<AdminAuctionListResponse> expected = new PageImpl<>(List.of());
		given(auctionRepository.findAdminAuctionList(null, null, pageable)).willReturn(expected);

		Page<AdminAuctionListResponse> result = auctionService.getAdminAuctions(null, null, pageable);

		assertThat(result).isSameAs(expected);
	}

	@Test
	void 운영자_목록_조회시_키워드의_앞뒤_공백을_지우고_넘긴다() {
		PageRequest pageable = PageRequest.of(0, 20);
		given(auctionRepository.findAdminAuctionList(any(), any(), any())).willReturn(Page.empty());

		auctionService.getAdminAuctions(AuctionStatus.FAILED, "  맥북 프로  ", pageable);

		then(auctionRepository).should().findAdminAuctionList(AuctionStatus.FAILED, "맥북 프로", pageable);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   ", "\t"})
	void 운영자_목록_조회시_키워드가_비어_있으면_null로_넘긴다(String keyword) {
		PageRequest pageable = PageRequest.of(0, 20);
		given(auctionRepository.findAdminAuctionList(any(), any(), any())).willReturn(Page.empty());

		auctionService.getAdminAuctions(null, keyword, pageable);

		then(auctionRepository).should().findAdminAuctionList(null, null, pageable);
	}

	// ===== 탈퇴 판단: 판매 중인 경매 (R-74) =====

	@Test
	void 판매_중인_경매가_있으면_true다() {
		given(auctionRepository.existsBySellerIdAndStatus(1L, AuctionStatus.ACTIVE)).willReturn(true);

		assertThat(auctionService.hasActiveAuctionAsSeller(1L)).isTrue();
	}

	@Test
	void 판매_중인_경매가_없으면_false다() {
		given(auctionRepository.existsBySellerIdAndStatus(1L, AuctionStatus.ACTIVE)).willReturn(false);

		assertThat(auctionService.hasActiveAuctionAsSeller(1L)).isFalse();
	}

	@Test
	void 판매_중_여부는_ACTIVE_상태로만_조회한다() {
		auctionService.hasActiveAuctionAsSeller(1L);

		then(auctionRepository).should().existsBySellerIdAndStatus(1L, AuctionStatus.ACTIVE);
		then(auctionRepository).shouldHaveNoMoreInteractions();
	}

	// ===== 내 판매 목록 =====

	@Test
	void 내_판매_목록은_회원을_찾아_저장소의_조회_결과를_그대로_돌려준다() {
		PageRequest pageable = PageRequest.of(0, 20);
		Page<AuctionListResponse> expected = new PageImpl<>(List.of(), pageable, 0);
		given(userRepository.findById(1L)).willReturn(Optional.of(seller));
		given(auctionRepository.findUserAuctionList(seller, AuctionStatus.ACTIVE, pageable)).willReturn(expected);

		Page<AuctionListResponse> result = auctionService.getUserAuctions(1L, AuctionStatus.ACTIVE, pageable);

		assertThat(result).isSameAs(expected);
	}

	@Test
	void 내_판매_목록_조회시_회원이_없으면_USER_NOT_FOUND이고_목록을_조회하지_않는다() {
		given(userRepository.findById(1L)).willReturn(Optional.empty());

		assertErrorCode(() -> auctionService.getUserAuctions(1L, null, PageRequest.of(0, 20)),
			UserErrorCode.USER_NOT_FOUND);
		then(auctionRepository).should(never()).findUserAuctionList(any(), any(), any());
	}

	// ---- 경매 상세 조회 ----

	@Test
	void 상세_조회하면_경매_정보를_응답으로_돌려준다() {
		Auction auction = savedAuction();
		given(auctionRepository.findById(100L)).willReturn(Optional.of(auction));
		given(bidUnitPolicy.unitFor(10_000L)).willReturn(1_000L);

		AuctionResponse response = auctionService.getAuctionDetail(100L, null);

		assertThat(response.id()).isEqualTo(100L);
		assertThat(response.title()).isEqualTo("맥북 프로");
		assertThat(response.description()).isEqualTo("거의 새것");
		assertThat(response.category()).isEqualTo(new AuctionResponse.CategoryInfo(10L, "전자기기"));
		assertThat(response.sellerNickname()).isEqualTo("판매자");
		assertThat(response.imageUrls()).containsExactly("https://example.com/a.jpg", "https://example.com/b.jpg");
		assertThat(response.startPrice()).isEqualTo(10_000L);
		assertThat(response.currentPrice()).isEqualTo(10_000L);
		assertThat(response.buyNowPrice()).isEqualTo(50_000L);
		assertThat(response.bidCount()).isZero();
		assertThat(response.status()).isEqualTo(AuctionStatus.ACTIVE);
		assertThat(response.startAt()).isEqualTo(NOW);
		assertThat(response.endAt()).isEqualTo(NOW.plusDays(7));
		assertThat(response.extendCount()).isZero();
	}

	@Test
	void 상세_조회할_경매가_없으면_AUCTION_NOT_FOUND() {
		given(auctionRepository.findById(100L)).willReturn(Optional.empty());

		assertErrorCode(() -> auctionService.getAuctionDetail(100L, 1L), AuctionErrorCode.AUCTION_NOT_FOUND);
	}

	@Test
	void 판매자_본인이_조회하면_mine이_true다() {
		Auction auction = savedAuction();
		given(seller.getId()).willReturn(1L);
		given(auctionRepository.findById(100L)).willReturn(Optional.of(auction));
		given(bidUnitPolicy.unitFor(anyLong())).willReturn(1_000L);

		assertThat(auctionService.getAuctionDetail(100L, 1L).mine()).isTrue();
	}

	@Test
	void 다른_회원이_조회하면_mine이_false다() {
		Auction auction = savedAuction();
		given(seller.getId()).willReturn(1L);
		given(auctionRepository.findById(100L)).willReturn(Optional.of(auction));
		given(bidUnitPolicy.unitFor(anyLong())).willReturn(1_000L);

		assertThat(auctionService.getAuctionDetail(100L, 2L).mine()).isFalse();
	}

	@Test
	void 비로그인으로_조회하면_mine이_false다() {
		Auction auction = savedAuction();
		given(auctionRepository.findById(100L)).willReturn(Optional.of(auction));
		given(bidUnitPolicy.unitFor(anyLong())).willReturn(1_000L);

		assertThat(auctionService.getAuctionDetail(100L, null).mine()).isFalse();
	}

	@Test
	void 입찰이_없으면_최소_입찰가는_시작가다() {
		Auction auction = savedAuction();
		given(auctionRepository.findById(100L)).willReturn(Optional.of(auction));
		given(bidUnitPolicy.unitFor(10_000L)).willReturn(1_000L);

		assertThat(auctionService.getAuctionDetail(100L, null).minimumNextBid()).isEqualTo(10_000L);
	}

	@Test
	void 입찰이_있으면_최소_입찰가는_현재가에_입찰단위를_더한_값이다() {
		Auction auction = savedAuction();
		auction.applyBid(mock(User.class), 20_000L, NOW.plusHours(1));
		given(auctionRepository.findById(100L)).willReturn(Optional.of(auction));
		given(bidUnitPolicy.unitFor(20_000L)).willReturn(1_000L);

		AuctionResponse response = auctionService.getAuctionDetail(100L, null);

		assertThat(response.currentPrice()).isEqualTo(20_000L);
		assertThat(response.bidCount()).isEqualTo(1);
		assertThat(response.minimumNextBid()).isEqualTo(21_000L);
	}

	/** DB에 저장된 것처럼 id가 채워진 경매. 이미지 2장, 연장 꺼짐 */
	private Auction savedAuction() {
		given(seller.displayName()).willReturn("판매자");
		given(category.getId()).willReturn(10L);
		given(category.getName()).willReturn("전자기기");
		return buildAuction();
	}

	// ---- 경매 수정 (R-06) ----

	@Test
	void 보낸_필드만_수정하고_상세_응답을_돌려준다() {
		Auction auction = editableAuctionOf(1L);
		givenResponseStubs();
		given(bidUnitPolicy.unitFor(anyLong())).willReturn(1_000L);

		AuctionResponse response = auctionService.update(1L, 100L, updateRequest("아이패드", null, null, null));

		assertThat(response.title()).isEqualTo("아이패드");
		assertThat(response.description()).isEqualTo("거의 새것");
		assertThat(response.startPrice()).isEqualTo(10_000L);
		assertThat(response.buyNowPrice()).isEqualTo(50_000L);
		assertThat(response.imageUrls()).containsExactly("https://example.com/a.jpg", "https://example.com/b.jpg");
		assertThat(response.mine()).isTrue();
		then(categoryService).shouldHaveNoInteractions();
	}

	@Test
	void 시작가를_수정하면_현재가와_최소_입찰가도_바뀐다() {
		Auction auction = editableAuctionOf(1L);
		givenResponseStubs();
		given(bidUnitPolicy.unitFor(anyLong())).willReturn(1_000L);

		AuctionResponse response = auctionService.update(1L, 100L, updateRequest(null, 20_000L, null, null));

		assertThat(response.startPrice()).isEqualTo(20_000L);
		assertThat(response.currentPrice()).isEqualTo(20_000L);
		assertThat(response.minimumNextBid()).isEqualTo(20_000L);   // 입찰 0건이라 시작가
	}

	@Test
	void 카테고리와_이미지를_수정한다() {
		Auction auction = editableAuctionOf(1L);
		Category newCategory = mock(Category.class);
		given(newCategory.getId()).willReturn(20L);
		given(newCategory.getName()).willReturn("도서");
		given(categoryService.getLeafOrThrow(20L)).willReturn(newCategory);
		given(seller.displayName()).willReturn("판매자");
		given(bidUnitPolicy.unitFor(anyLong())).willReturn(1_000L);
		AuctionUpdateRequest request = new AuctionUpdateRequest(20L, null, null, null, null,
			List.of("https://example.com/new.jpg"));

		AuctionResponse response = auctionService.update(1L, 100L, request);

		assertThat(response.category()).isEqualTo(new AuctionResponse.CategoryInfo(20L, "도서"));
		assertThat(response.imageUrls()).containsExactly("https://example.com/new.jpg");
	}

	// ---- 업로드 이미지 연결 (R-83) ----

	@Test
	void 등록하면_저장한_경매에_이미지를_붙인다() {
		given(userRepository.findById(1L)).willReturn(Optional.of(seller));
		given(categoryService.getLeafOrThrow(10L)).willReturn(category);
		given(auctionRepository.save(any(Auction.class))).willAnswer(invocation -> {
			Auction auction = invocation.getArgument(0);
			ReflectionTestUtils.setField(auction, "id", 100L);
			return auction;
		});

		auctionService.create(1L, request(7, ONE_IMAGE));

		then(imageService).should().attachToAuction(1L, 100L, ONE_IMAGE);
	}

	@Test
	void 등록할_이미지가_남의_것이면_IMAGE_NOT_OWNER() {
		givenSellerAndCategoryExist();
		willThrow(new BusinessException(ImageErrorCode.IMAGE_NOT_OWNER))
			.given(imageService).attachToAuction(eq(1L), any(), eq(ONE_IMAGE));

		assertErrorCode(() -> auctionService.create(1L, request(7, ONE_IMAGE)), ImageErrorCode.IMAGE_NOT_OWNER);
	}

	@Test
	void 이미지를_수정하면_새_목록을_붙이고_빠진_이미지만_뗀다() {
		editableAuctionOf(1L);   // 기존 이미지 a, b
		givenResponseStubs();
		given(bidUnitPolicy.unitFor(anyLong())).willReturn(1_000L);
		List<String> newUrls = List.of("https://example.com/b.jpg", "https://example.com/c.jpg");

		auctionService.update(1L, 100L, updateRequest(null, null, null, newUrls));

		then(imageService).should().attachToAuction(1L, 100L, newUrls);
		then(imageService).should().detachFromAuction(eq(100L),
			argThat(removed -> removed.size() == 1 && removed.contains("https://example.com/a.jpg")));
	}

	@Test
	void 이미지를_보내지_않으면_붙이거나_떼지_않는다() {
		editableAuctionOf(1L);
		givenResponseStubs();
		given(bidUnitPolicy.unitFor(anyLong())).willReturn(1_000L);

		auctionService.update(1L, 100L, updateRequest("아이패드", null, null, null));

		then(imageService).shouldHaveNoInteractions();
	}

	@Test
	void 수정할_이미지가_다른_경매에_붙어_있으면_IMAGE_ALREADY_ATTACHED이고_바뀌지_않는다() {
		Auction auction = editableAuctionOf(1L);
		List<String> newUrls = List.of("https://example.com/c.jpg");
		willThrow(new BusinessException(ImageErrorCode.IMAGE_ALREADY_ATTACHED))
			.given(imageService).attachToAuction(1L, 100L, newUrls);

		assertErrorCode(() -> auctionService.update(1L, 100L, updateRequest("아이패드", null, null, newUrls)),
			ImageErrorCode.IMAGE_ALREADY_ATTACHED);
		assertThat(auction.getTitle()).isEqualTo("맥북 프로");
		assertThat(auction.getImages()).extracting(AuctionImage::getUrl)
			.containsExactly("https://example.com/a.jpg", "https://example.com/b.jpg");
	}

	@Test
	void 수정할_경매가_없으면_AUCTION_NOT_FOUND() {
		given(auctionRepository.findForEditById(100L)).willReturn(Optional.empty());

		assertErrorCode(() -> auctionService.update(1L, 100L, updateRequest("아이패드", null, null, null)),
			AuctionErrorCode.AUCTION_NOT_FOUND);
	}

	@Test
	void 판매자가_아니면_AUCTION_NOT_OWNER이고_수정하지_않는다() {
		Auction auction = editableAuctionOf(1L);

		assertErrorCode(() -> auctionService.update(2L, 100L, updateRequest("아이패드", null, null, null)),
			AuctionErrorCode.AUCTION_NOT_OWNER);
		assertThat(auction.getTitle()).isEqualTo("맥북 프로");
	}

	@Test
	void 탈퇴한_판매자가_수정하면_USER_WITHDRAWN이고_수정하지_않는다() {   // R-78
		Auction auction = editableAuctionOf(1L);
		given(seller.isWithdrawn()).willReturn(true);

		assertErrorCode(() -> auctionService.update(1L, 100L, updateRequest("아이패드", null, null, null)),
			UserErrorCode.USER_WITHDRAWN);
		assertThat(auction.getTitle()).isEqualTo("맥북 프로");
	}

	@Test
	void 입찰이_있으면_AUCTION_NOT_EDITABLE이고_수정하지_않는다() {
		Auction auction = editableAuctionOf(1L);
		auction.applyBid(mock(User.class), 20_000L, NOW.plusHours(1));

		assertErrorCode(() -> auctionService.update(1L, 100L, updateRequest("아이패드", null, null, null)),
			AuctionErrorCode.AUCTION_NOT_EDITABLE);
		assertThat(auction.getTitle()).isEqualTo("맥북 프로");
	}

	@Test
	void 진행중이_아니면_AUCTION_NOT_EDITABLE() {
		Auction auction = editableAuctionOf(1L);
		auction.markBoughtNow();

		assertErrorCode(() -> auctionService.update(1L, 100L, updateRequest("아이패드", null, null, null)),
			AuctionErrorCode.AUCTION_NOT_EDITABLE);
	}

	@Test
	void 시작가만_올려도_기존_즉시구매가_이상이면_BUY_NOW_PRICE_INVALID() {
		Auction auction = editableAuctionOf(1L);   // 즉시구매가 50,000

		assertErrorCode(() -> auctionService.update(1L, 100L, updateRequest(null, 50_000L, null, null)),
			AuctionErrorCode.BUY_NOW_PRICE_INVALID);
		assertThat(auction.getStartPrice()).isEqualTo(10_000L);
	}

	@Test
	void 즉시구매가만_내려도_기존_시작가_이하면_BUY_NOW_PRICE_INVALID() {
		editableAuctionOf(1L);   // 시작가 10,000

		assertErrorCode(() -> auctionService.update(1L, 100L, updateRequest(null, null, 10_000L, null)),
			AuctionErrorCode.BUY_NOW_PRICE_INVALID);
	}

	@ParameterizedTest
	@ValueSource(longs = {900L, 10_050L})
	void 수정한_가격이_100원_단위가_아니거나_1000원_미만이면_PRICE_UNIT_INVALID(long startPrice) {
		editableAuctionOf(1L);

		assertErrorCode(() -> auctionService.update(1L, 100L, updateRequest(null, startPrice, null, null)),
			AuctionErrorCode.PRICE_UNIT_INVALID);
	}

	@Test
	void 수정한_이미지가_10장을_넘으면_IMAGE_COUNT_INVALID() {
		Auction auction = editableAuctionOf(1L);

		assertErrorCode(() -> auctionService.update(1L, 100L,
				updateRequest(null, null, null, Collections.nCopies(11, "https://example.com/a.jpg"))),
			AuctionErrorCode.IMAGE_COUNT_INVALID);
		assertThat(auction.getImages()).hasSize(2);
	}

	@Test
	void 수정할_카테고리가_없으면_CATEGORY_NOT_FOUND() {
		Auction auction = editableAuctionOf(1L);
		given(categoryService.getLeafOrThrow(99L))
			.willThrow(new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND));

		assertErrorCode(() -> auctionService.update(1L, 100L,
				new AuctionUpdateRequest(99L, "아이패드", null, null, null, null)),
			CategoryErrorCode.CATEGORY_NOT_FOUND);
		assertThat(auction.getTitle()).isEqualTo("맥북 프로");
	}

	@Test
	void 대분류로_수정하면_CATEGORY_NOT_LEAF이고_바뀌지_않는다() {   // R-91
		Auction auction = editableAuctionOf(1L);
		given(categoryService.getLeafOrThrow(30L))
			.willThrow(new BusinessException(CategoryErrorCode.CATEGORY_NOT_LEAF));

		assertErrorCode(() -> auctionService.update(1L, 100L,
				new AuctionUpdateRequest(30L, "아이패드", null, null, null, null)),
			CategoryErrorCode.CATEGORY_NOT_LEAF);
		assertThat(auction.getTitle()).isEqualTo("맥북 프로");
	}

	// ---- 경매 취소 (R-06) ----

	@Test
	void 판매자가_취소하면_CANCELED가_되고_byAdmin_false_이벤트를_발행한다() {
		Auction auction = editableAuctionOf(1L);

		auctionService.cancel(1L, 100L);

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.CANCELED);
		then(eventPublisher).should().publishEvent(
			new AuctionCanceledEvent(100L, "맥북 프로", 1L, null, false));
	}

	@Test
	void 취소할_경매가_없으면_AUCTION_NOT_FOUND이고_이벤트를_발행하지_않는다() {
		given(auctionRepository.findForEditById(100L)).willReturn(Optional.empty());

		assertErrorCode(() -> auctionService.cancel(1L, 100L), AuctionErrorCode.AUCTION_NOT_FOUND);
		then(eventPublisher).shouldHaveNoInteractions();
	}

	@Test
	void 판매자가_아니면_AUCTION_NOT_OWNER이고_취소하지_않는다() {
		Auction auction = editableAuctionOf(1L);

		assertErrorCode(() -> auctionService.cancel(2L, 100L), AuctionErrorCode.AUCTION_NOT_OWNER);
		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
		then(eventPublisher).shouldHaveNoInteractions();
	}

	@Test
	void 입찰이_있으면_AUCTION_NOT_EDITABLE이고_취소하지_않는다() {
		Auction auction = editableAuctionOf(1L);
		auction.applyBid(mock(User.class), 20_000L, NOW.plusHours(1));

		assertErrorCode(() -> auctionService.cancel(1L, 100L), AuctionErrorCode.AUCTION_NOT_EDITABLE);
		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
		then(eventPublisher).shouldHaveNoInteractions();
	}

	@Test
	void 이미_취소된_경매를_다시_취소하면_AUCTION_NOT_EDITABLE() {
		Auction auction = editableAuctionOf(1L);
		auction.cancel();

		assertErrorCode(() -> auctionService.cancel(1L, 100L), AuctionErrorCode.AUCTION_NOT_EDITABLE);
		then(eventPublisher).shouldHaveNoInteractions();
	}

	// ---- 운영자 강제 취소 (R-61) ----

	@Test
	void 운영자가_입찰_있는_경매를_취소하면_최고_입찰자_포인트를_풀고_byAdmin_true_이벤트를_발행한다() {
		Auction auction = auctionForAdmin();
		User bidder = mock(User.class);
		given(bidder.getId()).willReturn(5L);
		auction.applyBid(bidder, 20_000L, NOW.plusHours(1));
		givenAdmin(9L);

		auctionService.adminCancel(9L, 100L);

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.CANCELED);
		then(pointService).should().unlockBid(100L, 5L, 20_000L);   // 운영자(9L)가 아니라 최고 입찰자(5L)
		then(eventPublisher).should().publishEvent(
			new AuctionCanceledEvent(100L, "맥북 프로", 1L, 5L, true));
	}

	@Test
	void 운영자가_입찰_없는_경매를_취소하면_포인트는_건드리지_않고_최고_입찰자_없이_이벤트를_발행한다() {
		Auction auction = auctionForAdmin();
		givenAdmin(9L);

		auctionService.adminCancel(9L, 100L);

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.CANCELED);
		then(pointService).shouldHaveNoInteractions();
		then(eventPublisher).should().publishEvent(
			new AuctionCanceledEvent(100L, "맥북 프로", 1L, null, true));
	}

	@Test
	void 운영자_취소할_경매가_없으면_AUCTION_NOT_FOUND() {
		given(auctionRepository.findById(100L)).willReturn(Optional.empty());

		assertErrorCode(() -> auctionService.adminCancel(9L, 100L), AuctionErrorCode.AUCTION_NOT_FOUND);
		then(pointService).shouldHaveNoInteractions();
		then(eventPublisher).shouldHaveNoInteractions();
	}

	@Test
	void 진행중이_아닌_경매를_운영자가_취소하면_AUCTION_NOT_EDITABLE이고_포인트와_이벤트는_없다() {
		Auction auction = auctionForAdmin();
		User bidder = mock(User.class);
		auction.applyBid(bidder, 20_000L, NOW.plusHours(1));
		auction.markBoughtNow();
		givenAdmin(9L);

		assertErrorCode(() -> auctionService.adminCancel(9L, 100L), AuctionErrorCode.AUCTION_NOT_EDITABLE);
		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.BOUGHT_NOW);
		then(pointService).shouldHaveNoInteractions();
		then(eventPublisher).shouldHaveNoInteractions();
	}

	@Test
	void 운영자가_아니면_AUCTION_NOT_OWNER이고_취소하지_않는다() {
		Auction auction = auctionForAdmin();
		User user = mock(User.class);
		given(user.getRole()).willReturn(Role.USER);
		given(userRepository.findById(9L)).willReturn(Optional.of(user));

		assertErrorCode(() -> auctionService.adminCancel(9L, 100L), AuctionErrorCode.AUCTION_NOT_OWNER);
		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
		then(eventPublisher).shouldHaveNoInteractions();
	}

	// ---- 경매 종료 (R-41, R-42) ----

	@Test
	void 마감된_경매에_입찰이_있으면_SOLD가_되고_최고_입찰자와_낙찰_거래를_만든다() {
		Auction auction = auctionForAdmin();
		User bidder = mock(User.class);
		auction.applyBid(bidder, 20_000L, NOW.minusDays(1));
		expire(auction);

		auctionService.close(100L);

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.SOLD);
		then(tradeService).should().createTrade(auction, bidder, TradeType.BID_WIN, 20_000L);
		then(eventPublisher).shouldHaveNoInteractions();
	}

	@Test
	void 마감된_경매에_입찰이_없으면_FAILED가_되고_유찰_이벤트를_발행한다() {
		Auction auction = auctionForAdmin();
		expire(auction);

		auctionService.close(100L);

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.FAILED);
		then(eventPublisher).should().publishEvent(new AuctionFailedEvent(100L, "맥북 프로", 1L));
		then(tradeService).shouldHaveNoInteractions();
	}

	@Test
	void 마감_시각이_아직이면_종료하지_않는다() {
		Auction auction = auctionForAdmin();   // endAt = NOW + 7일

		auctionService.close(100L);

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
		then(tradeService).shouldHaveNoInteractions();
		then(eventPublisher).shouldHaveNoInteractions();
	}

	@Test
	void 마감_시각과_현재가_같으면_종료한다() {
		Auction auction = auctionForAdmin();
		ReflectionTestUtils.setField(auction, "endAt", NOW);   // isOpenAt은 now < endAt일 때만 열림

		auctionService.close(100L);

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.FAILED);
	}

	@Test
	void 조회_후_그사이_즉시구매된_경매는_건너뛴다() {
		Auction auction = auctionForAdmin();
		auction.applyBid(mock(User.class), 50_000L, NOW.minusDays(1));
		auction.markBoughtNow();
		expire(auction);

		auctionService.close(100L);

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.BOUGHT_NOW);
		then(tradeService).shouldHaveNoInteractions();
		then(eventPublisher).shouldHaveNoInteractions();
	}

	@Test
	void 종료할_경매가_없으면_AUCTION_NOT_FOUND() {
		given(auctionRepository.findById(100L)).willReturn(Optional.empty());

		assertErrorCode(() -> auctionService.close(100L), AuctionErrorCode.AUCTION_NOT_FOUND);
	}

	@Test
	void 종료_대상은_현재_시각_기준으로_진행중_경매를_조회한다() {
		given(auctionRepository.findIdsByStatusAndEndAtNotAfter(AuctionStatus.ACTIVE, NOW)).willReturn(List.of(1L, 2L));

		assertThat(auctionService.findIdsToClose()).containsExactly(1L, 2L);
	}

	// ---- 마감된 경매는 취소 불가 (팀 결정) ----

	@Test
	void 마감_시각이_지난_경매는_판매자가_취소할_수_없다() {
		Auction auction = editableAuctionOf(1L);
		expire(auction);

		assertErrorCode(() -> auctionService.cancel(1L, 100L), AuctionErrorCode.AUCTION_NOT_EDITABLE);
		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);   // 스케줄러가 FAILED로 끝낼 경매
		then(eventPublisher).shouldHaveNoInteractions();
	}

	@Test
	void 마감_시각과_현재가_같아도_판매자가_취소할_수_없다() {
		Auction auction = editableAuctionOf(1L);
		ReflectionTestUtils.setField(auction, "endAt", NOW);

		assertErrorCode(() -> auctionService.cancel(1L, 100L), AuctionErrorCode.AUCTION_NOT_EDITABLE);
	}

	@Test
	void 마감_시각이_지난_경매는_운영자도_취소할_수_없고_포인트를_풀지_않는다() {
		Auction auction = auctionForAdmin();
		auction.applyBid(mock(User.class), 20_000L, NOW.minusDays(1));
		expire(auction);
		givenAdmin(9L);

		assertErrorCode(() -> auctionService.adminCancel(9L, 100L), AuctionErrorCode.AUCTION_NOT_EDITABLE);
		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);   // 스케줄러가 SOLD로 끝낼 경매
		then(pointService).shouldHaveNoInteractions();
		then(eventPublisher).shouldHaveNoInteractions();
	}

	private void expire(Auction auction) {
		ReflectionTestUtils.setField(auction, "endAt", NOW.minusMinutes(1));
	}

	/** 판매자 id가 1L인 진행 중 경매를 findById로 찾을 수 있게 한다 (운영자 취소는 findById로 조회) */
	private Auction auctionForAdmin() {
		lenient().when(seller.getId()).thenReturn(1L);   // 실패 케이스에서는 이벤트까지 가지 않아 쓰이지 않는다
		Auction auction = buildAuction();
		given(auctionRepository.findById(100L)).willReturn(Optional.of(auction));
		return auction;
	}

	private void givenAdmin(Long adminId) {
		User admin = mock(User.class);
		given(admin.getRole()).willReturn(Role.ADMIN);
		given(userRepository.findById(adminId)).willReturn(Optional.of(admin));
	}

	/** sellerId가 판매자인, 수정 가능한 경매를 저장소에서 찾을 수 있게 한다 */
	private Auction editableAuctionOf(Long sellerId) {
		given(seller.getId()).willReturn(sellerId);
		Auction auction = buildAuction();
		given(auctionRepository.findForEditById(100L)).willReturn(Optional.of(auction));
		return auction;
	}

	/** 응답(AuctionResponse.of)을 만들 때 읽는 판매자·카테고리 값 */
	private void givenResponseStubs() {
		given(seller.displayName()).willReturn("판매자");
		given(category.getId()).willReturn(10L);
		given(category.getName()).willReturn("전자기기");
	}

	private AuctionUpdateRequest updateRequest(String title, Long startPrice, Long buyNowPrice, List<String> imageUrls) {
		return new AuctionUpdateRequest(null, title, null, startPrice, buyNowPrice, imageUrls);
	}

	/** DB에 저장된 것처럼 id가 채워진 경매. 이미지 2장, 연장 꺼짐. 판매자·카테고리 스텁은 하지 않는다 */
	private Auction buildAuction() {
		Auction auction = Auction.builder()
			.seller(seller)
			.category(category)
			.title("맥북 프로")
			.description("거의 새것")
			.startPrice(10_000L)
			.buyNowPrice(50_000L)
			.startAt(NOW)
			.durationDays(7)
			.extendEnabled(false)
			.extendTriggerMinutes(30)
			.extendMinutes(60)
			.build();
		auction.addImage("https://example.com/a.jpg", 0);
		auction.addImage("https://example.com/b.jpg", 1);
		ReflectionTestUtils.setField(auction, "id", 100L);
		return auction;
	}

	private void assertErrorCode(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(expected);
	}

	private void givenSellerAndCategoryExist() {
		given(userRepository.findById(1L)).willReturn(Optional.of(seller));
		given(categoryService.getLeafOrThrow(10L)).willReturn(category);
		given(auctionRepository.save(any(Auction.class))).willAnswer(invocation -> invocation.getArgument(0));
	}

	private AuctionCreateRequest request(int durationDays, List<String> imageUrls) {
		return new AuctionCreateRequest(10L, "맥북 프로", "거의 새것", 10_000L, 50_000L, durationDays, imageUrls);
	}

	private AuctionCreateRequest priceRequest(long startPrice, Long buyNowPrice) {
		return new AuctionCreateRequest(10L, "맥북 프로", "거의 새것", startPrice, buyNowPrice, 7, ONE_IMAGE);
	}

	private AuctionPolicyProperties policy(boolean enabled, int triggerMinutes, int extendMinutes) {
		return new AuctionPolicyProperties(
			new AuctionPolicyProperties.Fee(List.of(new AuctionPolicyProperties.FeeTier(null, new BigDecimal("0.05")))),
			new AuctionPolicyProperties.BidUnit(List.of(new AuctionPolicyProperties.BidUnitTier(null, 1000))),
			new AuctionPolicyProperties.Extension(enabled, triggerMinutes, extendMinutes),
			new AuctionPolicyProperties.TradePolicy(3, 7),
			new AuctionPolicyProperties.PointPolicy(1_000_000L));
	}
}
