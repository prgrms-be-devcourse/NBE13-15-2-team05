package com.team5.auction.auction.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import static org.assertj.core.api.Assertions.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.dto.AuctionListResponse;
import com.team5.auction.auction.dto.AuctionResponse;
import com.team5.auction.auction.dto.AuctionUpdateRequest;
import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.auction.service.AuctionService;
import com.team5.auction.category.exception.CategoryErrorCode;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.exception.ErrorCode;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.SecurityConfig;
import com.team5.auction.common.security.SecurityErrorHandler;
import com.team5.auction.user.domain.Role;
import com.team5.auction.user.exception.UserErrorCode;

/** 경매 등록 API의 응답 형식(201 + ApiResponse), 요청 검증(400), 서비스 에러코드 응답을 확인합니다. DB 없이 돕니다. */
@WebMvcTest(AuctionController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class})
class AuctionControllerTest {

	private static final String VALID_BODY = """
		{
		  "categoryId": 10,
		  "title": "맥북 프로",
		  "description": "거의 새것",
		  "startPrice": 10000,
		  "buyNowPrice": 50000,
		  "durationDays": 7,
		  "imageUrls": ["https://example.com/a.jpg"]
		}
		""";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private AuctionService auctionService;

	@MockitoBean
	private JwtTokenProvider jwtTokenProvider;

	@Test
	void 경매를_등록하면_201과_경매ID를_돌려준다() throws Exception {
		Auction saved = mock(Auction.class);
		given(saved.getId()).willReturn(1L);
		given(auctionService.create(eq(7L), any())).willReturn(saved);

		mockMvc.perform(post("/api/auctions")
				.with(loginUser(7L))
				.contentType(MediaType.APPLICATION_JSON)
				.content(VALID_BODY))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.auctionId").value(1));
	}

	@Test
	void 즉시구매가_없이_등록해도_201을_돌려준다() throws Exception {
		Auction saved = mock(Auction.class);
		given(saved.getId()).willReturn(1L);
		given(auctionService.create(eq(7L), any())).willReturn(saved);
		String body = VALID_BODY.replace("\"buyNowPrice\": 50000,", "");

		mockMvc.perform(post("/api/auctions")
				.with(loginUser(7L))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.auctionId").value(1));
	}

	/** 서비스가 던진 BusinessException이 명세서(API 문서 C7)의 상태 코드·에러코드로 응답되는지 확인합니다. */
	@ParameterizedTest
	@MethodSource("registerErrorCodes")
	void 등록_검증에_실패하면_명세서의_에러코드로_응답한다(ErrorCode errorCode) throws Exception {
		given(auctionService.create(any(), any())).willThrow(new BusinessException(errorCode));

		mockMvc.perform(post("/api/auctions")
				.with(loginUser(7L))
				.contentType(MediaType.APPLICATION_JSON)
				.content(VALID_BODY))
			.andExpect(status().is(errorCode.status().value()))
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value(errorCode.code()))
			.andExpect(jsonPath("$.error.message").value(errorCode.message()));
	}

	static Stream<ErrorCode> registerErrorCodes() {
		return Stream.of(
			AuctionErrorCode.AUCTION_PERIOD_INVALID,   // 400, R-02
			AuctionErrorCode.PRICE_UNIT_INVALID,       // 400, R-08
			AuctionErrorCode.BUY_NOW_PRICE_INVALID,    // 400, R-03
			AuctionErrorCode.IMAGE_COUNT_INVALID,      // 400, R-09
			CategoryErrorCode.CATEGORY_NOT_FOUND,      // 404
			UserErrorCode.USER_NOT_FOUND);             // 404
	}

	@Test
	void 필수값이_빠지면_400과_필드별_오류를_돌려준다() throws Exception {
		String body = """
			{
			  "title": "",
			  "description": "거의 새것",
			  "startPrice": 10000,
			  "durationDays": 7
			}
			""";

		mockMvc.perform(post("/api/auctions")
				.with(loginUser(7L))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
			.andExpect(jsonPath("$.error.fieldErrors[?(@.field == 'categoryId')]").exists())
			.andExpect(jsonPath("$.error.fieldErrors[?(@.field == 'title')]").exists());
		then(auctionService).should(never()).create(any(), any());
	}

	@Test
	void 가격이_0_이하면_400을_돌려준다() throws Exception {
		String body = VALID_BODY.replace("\"startPrice\": 10000", "\"startPrice\": 0");

		mockMvc.perform(post("/api/auctions")
				.with(loginUser(7L))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.fieldErrors[?(@.field == 'startPrice')]").exists());
	}

	@Test
	void 이미지가_10장을_넘으면_400을_돌려준다() throws Exception {
		String elevenImages = String.join(",", java.util.Collections.nCopies(11, "\"https://example.com/a.jpg\""));
		String body = VALID_BODY.replace("[\"https://example.com/a.jpg\"]", "[" + elevenImages + "]");

		mockMvc.perform(post("/api/auctions")
				.with(loginUser(7L))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.fieldErrors[?(@.field == 'imageUrls')]").exists());
	}

	@Test
	void 로그인하지_않으면_401을_돌려준다() throws Exception {
		mockMvc.perform(post("/api/auctions")
				.contentType(MediaType.APPLICATION_JSON)
				.content(VALID_BODY))
			.andExpect(status().isUnauthorized());
		then(auctionService).should(never()).create(any(), any());
	}

	// ===== 경매 목록 조회 GET /api/auctions =====

	@Test
	void 목록을_파라미터_없이_조회하면_기본값으로_조회한다() throws Exception {
		given(auctionService.getAuctions(any(), any(), any(), any())).willReturn(Page.empty());

		mockMvc.perform(get("/api/auctions"))
			.andExpect(status().isOk());

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		then(auctionService).should().getAuctions(isNull(), eq(AuctionStatus.ACTIVE), isNull(), pageable.capture());
		assertThat(pageable.getValue().getPageNumber()).isZero();
		assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
		assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "endAt"));
	}

	@Test
	void 목록은_로그인하지_않아도_조회할_수_있다() throws Exception {
		given(auctionService.getAuctions(any(), any(), any(), any())).willReturn(Page.empty());

		mockMvc.perform(get("/api/auctions"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true));
	}

	@Test
	void 목록_조회_파라미터를_서비스에_그대로_넘긴다() throws Exception {
		given(auctionService.getAuctions(any(), any(), any(), any())).willReturn(Page.empty());

		mockMvc.perform(get("/api/auctions")
				.param("categoryId", "3")
				.param("status", "FAILED")
				.param("keyword", "맥북")
				.param("page", "2")
				.param("size", "5")
				.param("sort", "currentPrice,desc"))
			.andExpect(status().isOk());

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		then(auctionService).should().getAuctions(eq(3L), eq(AuctionStatus.FAILED), eq("맥북"), pageable.capture());
		assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
		assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
		assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "currentPrice"));
	}

	@Test
	void 목록을_PageResponse_형식으로_돌려준다() throws Exception {
		AuctionListResponse item = new AuctionListResponse(1L, "맥북 프로", "https://img.test/main.jpg", "전자기기",
			50_000L, null, 0, AuctionStatus.ACTIVE, LocalDateTime.of(2026, 11, 30, 20, 0));
		given(auctionService.getAuctions(any(), any(), any(), any()))
			.willReturn(new PageImpl<>(List.of(item), PageRequest.of(0, 1), 3));

		mockMvc.perform(get("/api/auctions").param("size", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[0].id").value(1))
			.andExpect(jsonPath("$.data.content[0].title").value("맥북 프로"))
			.andExpect(jsonPath("$.data.content[0].thumbnailUrl").value("https://img.test/main.jpg"))
			.andExpect(jsonPath("$.data.content[0].categoryName").value("전자기기"))
			.andExpect(jsonPath("$.data.content[0].buyNowPrice").doesNotExist())
			.andExpect(jsonPath("$.data.page").value(0))
			.andExpect(jsonPath("$.data.size").value(1))
			.andExpect(jsonPath("$.data.totalElements").value(3))
			.andExpect(jsonPath("$.data.totalPages").value(3))
			.andExpect(jsonPath("$.data.hasNext").value(true));
	}

	@Test
	void 목록_조회의_상태값이_잘못되면_400을_돌려준다() throws Exception {
		mockMvc.perform(get("/api/auctions").param("status", "WRONG"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
			.andExpect(jsonPath("$.error.fieldErrors[?(@.field == 'status')]").exists());
		then(auctionService).should(never()).getAuctions(any(), any(), any(), any());
	}

	@Test
	void 목록_조회의_카테고리ID가_숫자가_아니면_400을_돌려준다() throws Exception {
		mockMvc.perform(get("/api/auctions").param("categoryId", "abc"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
			.andExpect(jsonPath("$.error.fieldErrors[?(@.field == 'categoryId')]").exists());
		then(auctionService).should(never()).getAuctions(any(), any(), any(), any());
	}

	@Test
	void 검색어_길이가_맞지_않으면_400_SEARCH_KEYWORD_INVALID를_돌려준다() throws Exception {
		given(auctionService.getAuctions(any(), any(), eq("맥"), any()))
			.willThrow(new BusinessException(AuctionErrorCode.SEARCH_KEYWORD_INVALID));

		mockMvc.perform(get("/api/auctions").param("keyword", "맥"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("SEARCH_KEYWORD_INVALID"));
	}

	// ===== 경매 상세 조회 GET /api/auctions/{auctionId} =====

	@Test
	void 상세는_로그인하지_않아도_조회할_수_있고_viewerId로_null을_넘긴다() throws Exception {
		given(auctionService.getAuctionDetail(any(), any())).willReturn(detailResponse(false));

		mockMvc.perform(get("/api/auctions/1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.mine").value(false));

		then(auctionService).should().getAuctionDetail(eq(1L), isNull());
	}

	@Test
	void 로그인한_회원이_상세를_조회하면_회원ID를_viewerId로_넘긴다() throws Exception {
		given(auctionService.getAuctionDetail(any(), any())).willReturn(detailResponse(true));

		mockMvc.perform(get("/api/auctions/1").with(loginUser(7L)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.mine").value(true));

		then(auctionService).should().getAuctionDetail(eq(1L), eq(7L));
	}

	@Test
	void 상세를_명세서_형식으로_돌려준다() throws Exception {
		given(auctionService.getAuctionDetail(any(), any())).willReturn(detailResponse(false));

		mockMvc.perform(get("/api/auctions/1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.id").value(1))
			.andExpect(jsonPath("$.data.title").value("맥북 프로"))
			.andExpect(jsonPath("$.data.category.id").value(10))
			.andExpect(jsonPath("$.data.category.name").value("전자기기"))
			.andExpect(jsonPath("$.data.sellerNickname").value("판매자"))
			.andExpect(jsonPath("$.data.imageUrls[0]").value("https://img.test/a.jpg"))
			.andExpect(jsonPath("$.data.imageUrls[1]").value("https://img.test/b.jpg"))
			.andExpect(jsonPath("$.data.currentPrice").value(20_000))
			.andExpect(jsonPath("$.data.minimumNextBid").value(21_000))
			.andExpect(jsonPath("$.data.status").value("ACTIVE"));
	}

	@Test
	void 상세_조회할_경매가_없으면_404와_AUCTION_NOT_FOUND를_돌려준다() throws Exception {
		given(auctionService.getAuctionDetail(any(), any()))
			.willThrow(new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND));

		mockMvc.perform(get("/api/auctions/999"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value(AuctionErrorCode.AUCTION_NOT_FOUND.code()));
	}

	@Test
	void 상세_조회의_경매ID가_숫자가_아니면_400을_돌려준다() throws Exception {
		mockMvc.perform(get("/api/auctions/abc"))
			.andExpect(status().isBadRequest());
		then(auctionService).should(never()).getAuctionDetail(any(), any());
	}

	private AuctionResponse detailResponse(boolean mine) {
		return new AuctionResponse(1L, "맥북 프로", "거의 새것", new AuctionResponse.CategoryInfo(10L, "전자기기"),
			"판매자", List.of("https://img.test/a.jpg", "https://img.test/b.jpg"),
			10_000L, 20_000L, 50_000L, 21_000L, 1, AuctionStatus.ACTIVE,
			LocalDateTime.of(2026, 11, 25, 10, 0), LocalDateTime.of(2026, 12, 2, 10, 0), 0, mine);
	}

	// ===== 경매 수정 PATCH /api/auctions/{auctionId} =====

	@Test
	void 경매를_수정하면_200과_상세_응답을_돌려준다() throws Exception {
		given(auctionService.update(eq(7L), eq(1L), any())).willReturn(detailResponse(true));

		mockMvc.perform(patch("/api/auctions/1")
				.with(loginUser(7L))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\": \"맥북 프로\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.id").value(1))
			.andExpect(jsonPath("$.data.mine").value(true));
	}

	@Test
	void 보내지_않은_필드는_null로_서비스에_넘긴다() throws Exception {
		given(auctionService.update(any(), any(), any())).willReturn(detailResponse(true));

		mockMvc.perform(patch("/api/auctions/1")
				.with(loginUser(7L))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"startPrice\": 20000}"))
			.andExpect(status().isOk());

		ArgumentCaptor<AuctionUpdateRequest> request = ArgumentCaptor.forClass(AuctionUpdateRequest.class);
		then(auctionService).should().update(eq(7L), eq(1L), request.capture());
		assertThat(request.getValue().startPrice()).isEqualTo(20_000L);
		assertThat(request.getValue().title()).isNull();
		assertThat(request.getValue().buyNowPrice()).isNull();
		assertThat(request.getValue().imageUrls()).isNull();
	}

	@Test
	void 수정은_로그인하지_않으면_401을_돌려준다() throws Exception {
		mockMvc.perform(patch("/api/auctions/1")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\": \"맥북 프로\"}"))
			.andExpect(status().isUnauthorized());
		then(auctionService).should(never()).update(any(), any(), any());
	}

	@ParameterizedTest
	@MethodSource("updateErrorCodes")
	void 수정에_실패하면_명세서의_에러코드로_응답한다(ErrorCode errorCode) throws Exception {
		given(auctionService.update(any(), any(), any())).willThrow(new BusinessException(errorCode));

		mockMvc.perform(patch("/api/auctions/1")
				.with(loginUser(7L))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\": \"맥북 프로\"}"))
			.andExpect(status().is(errorCode.status().value()))
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value(errorCode.code()));
	}

	static Stream<ErrorCode> updateErrorCodes() {
		return Stream.of(
			AuctionErrorCode.AUCTION_NOT_FOUND,        // 404
			AuctionErrorCode.AUCTION_NOT_OWNER,        // 403
			AuctionErrorCode.AUCTION_NOT_EDITABLE,     // 409, R-06
			AuctionErrorCode.PRICE_UNIT_INVALID,       // 400, R-08
			AuctionErrorCode.BUY_NOW_PRICE_INVALID,    // 400, R-03
			AuctionErrorCode.IMAGE_COUNT_INVALID,      // 400, R-09
			CategoryErrorCode.CATEGORY_NOT_FOUND);     // 404
	}

	@ParameterizedTest
	@MethodSource("invalidUpdateBodies")
	void 수정_요청값이_잘못되면_400과_필드별_오류를_돌려준다(String body, String field) throws Exception {
		mockMvc.perform(patch("/api/auctions/1")
				.with(loginUser(7L))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
			.andExpect(jsonPath("$.error.fieldErrors[?(@.field == '" + field + "')]").exists());
		then(auctionService).should(never()).update(any(), any(), any());
	}

	static Stream<Arguments> invalidUpdateBodies() {
		String elevenImages = String.join(",", java.util.Collections.nCopies(11, "\"https://example.com/a.jpg\""));
		return Stream.of(
			Arguments.of("{\"title\": \"   \"}", "title"),
			Arguments.of("{\"title\": \"" + "a".repeat(101) + "\"}", "title"),
			Arguments.of("{\"description\": \"\"}", "description"),
			Arguments.of("{\"startPrice\": 0}", "startPrice"),
			Arguments.of("{\"buyNowPrice\": -1000}", "buyNowPrice"),
			Arguments.of("{\"imageUrls\": []}", "imageUrls"),
			Arguments.of("{\"imageUrls\": [" + elevenImages + "]}", "imageUrls"));
	}

	// ===== 경매 취소 POST /api/auctions/{auctionId}/cancel =====

	@Test
	void 경매를_취소하면_200과_빈_성공_응답을_돌려준다() throws Exception {
		mockMvc.perform(post("/api/auctions/1/cancel").with(loginUser(7L)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true));
		then(auctionService).should().cancel(7L, 1L);
	}

	@Test
	void 취소는_로그인하지_않으면_401을_돌려준다() throws Exception {
		mockMvc.perform(post("/api/auctions/1/cancel"))
			.andExpect(status().isUnauthorized());
		then(auctionService).should(never()).cancel(any(), any());
	}

	@ParameterizedTest
	@MethodSource("cancelErrorCodes")
	void 취소에_실패하면_명세서의_에러코드로_응답한다(ErrorCode errorCode) throws Exception {
		willThrow(new BusinessException(errorCode)).given(auctionService).cancel(any(), any());

		mockMvc.perform(post("/api/auctions/1/cancel").with(loginUser(7L)))
			.andExpect(status().is(errorCode.status().value()))
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value(errorCode.code()));
	}

	static Stream<ErrorCode> cancelErrorCodes() {
		return Stream.of(
			AuctionErrorCode.AUCTION_NOT_FOUND,        // 404
			AuctionErrorCode.AUCTION_NOT_OWNER,        // 403
			AuctionErrorCode.AUCTION_NOT_EDITABLE);    // 409, R-06
	}

	/** 토큰 발급 없이 테스트하려고, JWT 필터가 넣어줄 LoginUser를 직접 SecurityContext에 넣습니다. */
	private RequestPostProcessor loginUser(Long userId) {
		LoginUser loginUser = new LoginUser(userId, Role.USER);
		return authentication(new UsernamePasswordAuthenticationToken(
			loginUser, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}
}
