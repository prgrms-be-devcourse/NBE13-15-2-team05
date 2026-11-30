package com.team5.auction.trade.controller;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.SecurityConfig;
import com.team5.auction.common.security.SecurityErrorHandler;
import com.team5.auction.trade.domain.TradeRole;
import com.team5.auction.trade.domain.TradeStatus;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.trade.dto.TradeDetailResponse;
import com.team5.auction.trade.dto.TradeResponse;
import com.team5.auction.trade.exception.TradeErrorCode;
import com.team5.auction.trade.service.TradeService;
import com.team5.auction.user.domain.Role;

/** TradeController 슬라이스 테스트. 실제 토큰으로 요청하고, 서비스는 목으로 둡니다. */
@WebMvcTest(TradeController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, JwtTokenProvider.class})
@TestPropertySource(properties = {
	"jwt.secret=test-secret-key-must-be-at-least-32-bytes-long",
	"jwt.access-seconds=3600"
})
class TradeControllerTest {

	private static final Long USER_ID = 7L;
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 25, 10, 0);

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private TradeService tradeService;

	private String bearer() {
		return "Bearer " + jwtTokenProvider.createAccessToken(new LoginUser(USER_ID, Role.USER));
	}

	/** 구매자 시점의 SHIPPED 거래 상세. 수수료·정산금은 null */
	private TradeDetailResponse detail() {
		return new TradeDetailResponse(100L, 10L, "테스트 경매", TradeType.BID_WIN, 50_000L, TradeStatus.SHIPPED,
			NOW, NOW.plusDays(3), NOW.plusDays(7),
			new TradeDetailResponse.Counterpart("판매자", "010-2222-2222"), null, "1234567890",
			null, null, NOW, null, null, null);
	}

	@Nested
	class getTrades {

		@Test
		void role을_소문자로_받아_기본_페이징으로_조회한다() throws Exception {
			TradeResponse row = new TradeResponse(100L, 10L, "테스트 경매", TradeType.BUY_NOW, 50_000L,
				TradeStatus.PAID, NOW, NOW.plusDays(3), null);
			given(tradeService.getTrades(eq(USER_ID), eq(TradeRole.BUYER), isNull(), any()))
				.willReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));

			mockMvc.perform(get("/api/trades").param("role", "buyer")
					.header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.content[0].tradeId").value(100))
				.andExpect(jsonPath("$.data.content[0].status").value("PAID"))
				.andExpect(jsonPath("$.data.totalElements").value(1));

			// 기본 페이징: size 20, tradedAt 내림차순
			ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
			then(tradeService).should().getTrades(eq(USER_ID), eq(TradeRole.BUYER), isNull(), captor.capture());
			assertThat(captor.getValue().getPageSize()).isEqualTo(20);
			assertThat(captor.getValue().getSort().getOrderFor("tradedAt").getDirection())
				.isEqualTo(Sort.Direction.DESC);
		}

		@Test
		void status를_주면_그대로_넘긴다() throws Exception {
			given(tradeService.getTrades(eq(USER_ID), eq(TradeRole.SELLER), eq(TradeStatus.SHIPPED), any()))
				.willReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

			mockMvc.perform(get("/api/trades").param("role", "SELLER").param("status", "SHIPPED")
					.header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isOk());

			then(tradeService).should().getTrades(eq(USER_ID), eq(TradeRole.SELLER), eq(TradeStatus.SHIPPED), any());
		}

		@Test
		void role이_없으면_400_INVALID_INPUT() throws Exception {
			mockMvc.perform(get("/api/trades").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

			then(tradeService).shouldHaveNoInteractions();
		}

		@Test
		void role이_잘못되면_400_INVALID_INPUT() throws Exception {
			mockMvc.perform(get("/api/trades").param("role", "admin")
					.header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

			then(tradeService).shouldHaveNoInteractions();
		}

		@Test
		void 토큰이_없으면_401() throws Exception {
			mockMvc.perform(get("/api/trades").param("role", "buyer"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));

			then(tradeService).shouldHaveNoInteractions();
		}
	}

	@Nested
	class getTrade {

		@Test
		void 토큰의_userId로_상세를_조회한다() throws Exception {
			given(tradeService.getTrade(USER_ID, 100L)).willReturn(detail());

			mockMvc.perform(get("/api/trades/100").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tradeId").value(100))
				.andExpect(jsonPath("$.data.counterpart.nickname").value("판매자"))
				.andExpect(jsonPath("$.data.counterpart.phone").value("010-2222-2222"))
				.andExpect(jsonPath("$.data.feeAmount").doesNotExist());
		}

		@Test
		void 당사자가_아니면_403_TRADE_NOT_PARTICIPANT() throws Exception {
			given(tradeService.getTrade(USER_ID, 100L))
				.willThrow(new BusinessException(TradeErrorCode.TRADE_NOT_PARTICIPANT));

			mockMvc.perform(get("/api/trades/100").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("TRADE_NOT_PARTICIPANT"));
		}

		@Test
		void 거래가_없으면_404_TRADE_NOT_FOUND() throws Exception {
			given(tradeService.getTrade(USER_ID, 999L))
				.willThrow(new BusinessException(TradeErrorCode.TRADE_NOT_FOUND));

			mockMvc.perform(get("/api/trades/999").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error.code").value("TRADE_NOT_FOUND"));
		}
	}

	@Nested
	class registerTracking {

		private ResultActions patchTracking(String json) throws Exception {
			return mockMvc.perform(patch("/api/trades/100/tracking")
				.header(HttpHeaders.AUTHORIZATION, bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content(json));
		}

		@Test
		void 송장번호를_등록하면_상세를_돌려준다() throws Exception {
			given(tradeService.registerTracking(USER_ID, 100L, "1234567890")).willReturn(detail());

			patchTracking("""
				{ "trackingNumber": "1234567890" }
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("SHIPPED"))
				.andExpect(jsonPath("$.data.trackingNumber").value("1234567890"));

			then(tradeService).should().registerTracking(USER_ID, 100L, "1234567890");
		}

		@Test
		void 송장번호가_비어있으면_400이고_서비스를_호출하지_않는다() throws Exception {
			patchTracking("{}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.error.fieldErrors[0].field").value("trackingNumber"));

			then(tradeService).shouldHaveNoInteractions();
		}

		@Test
		void 송장번호가_10자리_미만이면_400이고_서비스를_호출하지_않는다() throws Exception {
			patchTracking("""
				{ "trackingNumber": "123456789" }
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

			then(tradeService).shouldHaveNoInteractions();
		}

		@Test
		void PAID가_아니면_409_TRADE_INVALID_STATUS() throws Exception {
			given(tradeService.registerTracking(USER_ID, 100L, "1234567890"))
				.willThrow(new BusinessException(TradeErrorCode.TRADE_INVALID_STATUS));

			patchTracking("""
				{ "trackingNumber": "1234567890" }
				""")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("TRADE_INVALID_STATUS"));
		}
	}

	@Nested
	class confirmTrade {

		@Test
		void 구매확정하면_상세를_돌려준다() throws Exception {
			given(tradeService.confirmTrade(USER_ID, 100L)).willReturn(detail());

			mockMvc.perform(post("/api/trades/100/confirm").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.tradeId").value(100));

			then(tradeService).should().confirmTrade(USER_ID, 100L);
		}

		@Test
		void SHIPPED가_아니면_409_TRADE_INVALID_STATUS() throws Exception {
			given(tradeService.confirmTrade(USER_ID, 100L))
				.willThrow(new BusinessException(TradeErrorCode.TRADE_INVALID_STATUS));

			mockMvc.perform(post("/api/trades/100/confirm").header(HttpHeaders.AUTHORIZATION, bearer()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("TRADE_INVALID_STATUS"));
		}
	}
}
