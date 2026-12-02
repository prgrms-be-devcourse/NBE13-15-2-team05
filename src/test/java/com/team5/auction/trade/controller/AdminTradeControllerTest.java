package com.team5.auction.trade.controller;

import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.SecurityConfig;
import com.team5.auction.common.security.SecurityErrorHandler;
import com.team5.auction.trade.domain.TradeStatus;
import com.team5.auction.trade.dto.AdminTradeResponse;
import com.team5.auction.trade.exception.TradeErrorCode;
import com.team5.auction.trade.service.TradeService;
import com.team5.auction.user.domain.Role;

/** AdminTradeController 슬라이스 테스트. 운영자만 거래를 취소·조회할 수 있는지 확인합니다. (R-55) */
@WebMvcTest(AdminTradeController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, JwtTokenProvider.class})
@TestPropertySource(properties = {
	"jwt.secret=test-secret-key-must-be-at-least-32-bytes-long",
	"jwt.access-seconds=3600"
})
class AdminTradeControllerTest {

	private static final Long ADMIN_ID = 1L;

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private TradeService tradeService;

	private String bearer(Role role) {
		return "Bearer " + jwtTokenProvider.createAccessToken(new LoginUser(ADMIN_ID, role));
	}

	@Test
	void 운영자가_취소하면_200이고_서비스를_호출한다() throws Exception {
		mockMvc.perform(post("/api/admin/trades/100/cancel").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true));

		then(tradeService).should().cancelTradeById(ADMIN_ID, 100L);
	}

	@Test
	void 일반_유저면_403이고_서비스를_호출하지_않는다() throws Exception {
		mockMvc.perform(post("/api/admin/trades/100/cancel").header(HttpHeaders.AUTHORIZATION, bearer(Role.USER)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

		then(tradeService).shouldHaveNoInteractions();
	}

	@Test
	void 토큰이_없으면_401() throws Exception {
		mockMvc.perform(post("/api/admin/trades/100/cancel"))
			.andExpect(status().isUnauthorized());

		then(tradeService).shouldHaveNoInteractions();
	}

	@Test
	void 확정된_거래면_409_TRADE_INVALID_STATUS() throws Exception {
		willThrow(new BusinessException(TradeErrorCode.TRADE_INVALID_STATUS))
			.given(tradeService).cancelTradeById(ADMIN_ID, 100L);

		mockMvc.perform(post("/api/admin/trades/100/cancel").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("TRADE_INVALID_STATUS"));
	}

	@Test
	void 거래가_없으면_404_TRADE_NOT_FOUND() throws Exception {
		willThrow(new BusinessException(TradeErrorCode.TRADE_NOT_FOUND))
			.given(tradeService).cancelTradeById(ADMIN_ID, 999L);

		mockMvc.perform(post("/api/admin/trades/999/cancel").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("TRADE_NOT_FOUND"));
	}

	@Test
	void 운영자가_거래_목록을_조회하면_200이고_페이지로_감싼다() throws Exception {
		AdminTradeResponse row = new AdminTradeResponse(
			100L, 10L, "테스트 경매", "구매자", "판매자", 50_000L, TradeStatus.PAID, LocalDateTime.of(2026, 11, 25, 10, 0));
		given(tradeService.getAdminTrade(eq(TradeStatus.PAID), any(Pageable.class)))
			.willReturn(new PageImpl<>(List.of(row)));

		mockMvc.perform(get("/api/admin/trades").param("status", "PAID")
				.header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content[0].tradeId").value(100))
			.andExpect(jsonPath("$.data.content[0].status").value("PAID"))
			.andExpect(jsonPath("$.data.totalElements").value(1));
	}

	@Test
	void 일반_유저가_거래_목록을_조회하면_403() throws Exception {
		mockMvc.perform(get("/api/admin/trades").header(HttpHeaders.AUTHORIZATION, bearer(Role.USER)))
			.andExpect(status().isForbidden());

		then(tradeService).shouldHaveNoInteractions();
	}
}
