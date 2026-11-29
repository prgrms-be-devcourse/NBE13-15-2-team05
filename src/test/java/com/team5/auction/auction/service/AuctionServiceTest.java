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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionImage;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.dto.AuctionCreateRequest;
import com.team5.auction.auction.dto.AuctionListResponse;
import com.team5.auction.auction.dto.AuctionResponse;
import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.auction.repository.AuctionRepository;
import com.team5.auction.bid.service.BidUnitPolicy;
import com.team5.auction.category.domain.Category;
import com.team5.auction.category.exception.CategoryErrorCode;
import com.team5.auction.category.repository.CategoryRepository;
import com.team5.auction.common.config.AuctionPolicyProperties;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.exception.ErrorCode;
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
	private CategoryRepository categoryRepository;
	@Mock
	private User seller;
	@Mock
	private Category category;
	@Mock
	private BidUnitPolicy bidUnitPolicy;

	private AuctionService auctionService;

	@BeforeEach
	void setUp() {
		Clock fixedClock = Clock.fixed(ZonedDateTime.of(NOW, ZONE).toInstant(), ZONE);
		auctionService = new AuctionService(fixedClock, policy(true, 30, 60),
			auctionRepository, userRepository, categoryRepository, bidUnitPolicy);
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
			auctionRepository, userRepository, categoryRepository, bidUnitPolicy);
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
		given(categoryRepository.findById(10L)).willReturn(Optional.empty());

		assertErrorCode(() -> auctionService.create(1L, request(7, List.of("https://example.com/a.jpg"))),
			CategoryErrorCode.CATEGORY_NOT_FOUND);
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
		given(seller.getNickname()).willReturn("판매자");
		given(category.getId()).willReturn(10L);
		given(category.getName()).willReturn("전자기기");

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
		given(categoryRepository.findById(10L)).willReturn(Optional.of(category));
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
