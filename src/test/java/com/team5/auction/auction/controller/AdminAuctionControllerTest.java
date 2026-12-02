package com.team5.auction.auction.controller;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.dto.AdminAuctionListResponse;
import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.auction.service.AuctionService;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.SecurityConfig;
import com.team5.auction.common.security.SecurityErrorHandler;
import com.team5.auction.user.domain.Role;

/**
 * AdminAuctionController 슬라이스 테스트.
 * 운영자만 경매를 강제 취소(R-61)하고, 운영자 경매 목록(R-131)을 조회할 수 있는지 확인합니다.
 */
@WebMvcTest(AdminAuctionController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, JwtTokenProvider.class})
@TestPropertySource(properties = {
	"jwt.secret=test-secret-key-must-be-at-least-32-bytes-long",
	"jwt.access-seconds=3600"
})
class AdminAuctionControllerTest {

	private static final Long ADMIN_ID = 1L;

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private AuctionService auctionService;

	private String bearer(Role role) {
		return "Bearer " + jwtTokenProvider.createAccessToken(new LoginUser(ADMIN_ID, role));
	}

	@Test
	void 운영자가_취소하면_200이고_서비스를_호출한다() throws Exception {
		mockMvc.perform(post("/api/admin/auctions/100/cancel").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true));

		then(auctionService).should().adminCancel(ADMIN_ID, 100L);
	}

	@Test
	void 일반_유저면_403이고_서비스를_호출하지_않는다() throws Exception {
		mockMvc.perform(post("/api/admin/auctions/100/cancel").header(HttpHeaders.AUTHORIZATION, bearer(Role.USER)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

		then(auctionService).shouldHaveNoInteractions();
	}

	@Test
	void 토큰이_없으면_401() throws Exception {
		mockMvc.perform(post("/api/admin/auctions/100/cancel"))
			.andExpect(status().isUnauthorized());

		then(auctionService).shouldHaveNoInteractions();
	}

	@Test
	void 진행중이_아닌_경매면_409_AUCTION_NOT_EDITABLE() throws Exception {
		willThrow(new BusinessException(AuctionErrorCode.AUCTION_NOT_EDITABLE))
			.given(auctionService).adminCancel(ADMIN_ID, 100L);

		mockMvc.perform(post("/api/admin/auctions/100/cancel").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("AUCTION_NOT_EDITABLE"));
	}

	@Test
	void 경매가_없으면_404_AUCTION_NOT_FOUND() throws Exception {
		willThrow(new BusinessException(AuctionErrorCode.AUCTION_NOT_FOUND))
			.given(auctionService).adminCancel(ADMIN_ID, 999L);

		mockMvc.perform(post("/api/admin/auctions/999/cancel").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("AUCTION_NOT_FOUND"));
	}

	// ===== 운영자 경매 목록 GET /api/admin/auctions (R-131) =====

	@Test
	void 운영자가_상태를_생략하면_null을_넘겨_전체_상태를_조회한다() throws Exception {
		given(auctionService.getAdminAuctions(any(), any(), any())).willReturn(Page.empty());

		mockMvc.perform(get("/api/admin/auctions").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true));

		then(auctionService).should().getAdminAuctions(isNull(), isNull(), any());
	}

	@Test
	void 운영자_목록은_기본_20개씩_마감_임박순으로_조회한다() throws Exception {
		given(auctionService.getAdminAuctions(any(), any(), any())).willReturn(Page.empty());

		mockMvc.perform(get("/api/admin/auctions").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
			.andExpect(status().isOk());

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		then(auctionService).should().getAdminAuctions(any(), any(), pageable.capture());
		assertThat(pageable.getValue().getPageNumber()).isZero();
		assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
		assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "endAt"));
	}

	@Test
	void 운영자_목록_조회_파라미터를_서비스에_그대로_넘긴다() throws Exception {
		given(auctionService.getAdminAuctions(any(), any(), any())).willReturn(Page.empty());

		mockMvc.perform(get("/api/admin/auctions").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN))
				.param("status", "CANCELED")
				.param("keyword", "맥북")
				.param("page", "1")
				.param("size", "5")
				.param("sort", "createdAt,desc"))
			.andExpect(status().isOk());

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		then(auctionService).should().getAdminAuctions(eq(AuctionStatus.CANCELED), eq("맥북"), pageable.capture());
		assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
		assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
		assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
	}

	@Test
	void 운영자_목록은_판매자와_최고_입찰자_닉네임을_포함한_PageResponse로_돌려준다() throws Exception {
		AdminAuctionListResponse item = new AdminAuctionListResponse(1L, "맥북 프로", "판매자", "구매자",
			"https://img.test/main.jpg", "전자기기", 50_000L, null, 3, AuctionStatus.SOLD,
			LocalDateTime.of(2026, 11, 30, 20, 0));
		given(auctionService.getAdminAuctions(any(), any(), any()))
			.willReturn(new PageImpl<>(List.of(item), PageRequest.of(0, 1), 3));

		mockMvc.perform(get("/api/admin/auctions").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN))
				.param("size", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[0].id").value(1))
			.andExpect(jsonPath("$.data.content[0].title").value("맥북 프로"))
			.andExpect(jsonPath("$.data.content[0].sellerNickname").value("판매자"))
			.andExpect(jsonPath("$.data.content[0].buyerNickname").value("구매자"))
			.andExpect(jsonPath("$.data.content[0].categoryName").value("전자기기"))
			.andExpect(jsonPath("$.data.content[0].bidCount").value(3))
			.andExpect(jsonPath("$.data.content[0].status").value("SOLD"))
			.andExpect(jsonPath("$.data.totalElements").value(3))
			.andExpect(jsonPath("$.data.hasNext").value(true));
	}

	@Test
	void 운영자_목록의_상태값이_잘못되면_400을_돌려준다() throws Exception {
		mockMvc.perform(get("/api/admin/auctions").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN))
				.param("status", "WRONG"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

		then(auctionService).shouldHaveNoInteractions();
	}

	@Test
	void 일반_유저는_운영자_목록을_조회할_수_없다() throws Exception {
		mockMvc.perform(get("/api/admin/auctions").header(HttpHeaders.AUTHORIZATION, bearer(Role.USER)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

		then(auctionService).shouldHaveNoInteractions();
	}

	@Test
	void 토큰_없이_운영자_목록을_조회하면_401() throws Exception {
		mockMvc.perform(get("/api/admin/auctions"))
			.andExpect(status().isUnauthorized());

		then(auctionService).shouldHaveNoInteractions();
	}
}
