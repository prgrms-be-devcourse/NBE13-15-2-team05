package com.team5.auction.auction.controller;

import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.auction.service.AuctionService;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.SecurityConfig;
import com.team5.auction.common.security.SecurityErrorHandler;
import com.team5.auction.user.domain.Role;

/** AdminAuctionController 슬라이스 테스트. 운영자만 경매를 강제 취소할 수 있는지 확인합니다. (R-61) */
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
}
