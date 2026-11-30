package com.team5.auction.point.controller;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.SecurityConfig;
import com.team5.auction.common.security.SecurityErrorHandler;
import com.team5.auction.point.dto.BalanceResponse;
import com.team5.auction.point.exception.PointErrorCode;
import com.team5.auction.point.service.PointQueryService;
import com.team5.auction.point.service.PointService;
import com.team5.auction.user.domain.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** PointController 슬라이스 테스트 (R-23). 실제 토큰으로 요청하고, 서비스는 목으로 둔다 */
@WebMvcTest(PointController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, JwtTokenProvider.class})
@TestPropertySource(properties = {
        "jwt.secret=test-secret-key-must-be-at-least-32-bytes-long",
        "jwt.access-seconds=3600"
})
class PointControllerTest {

    private static final Long USER_ID = 7L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private PointService pointService;
    @MockitoBean
    private PointQueryService pointQueryService;

    private String bearer() {
        return "Bearer " + jwtTokenProvider.createAccessToken(new LoginUser(USER_ID, Role.USER));
    }

    private ResultActions charge(String json) throws Exception {
        return mockMvc.perform(post("/api/users/me/charge")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    @Test
    void 충전하면_토큰의_userId로_충전하고_충전_후_잔액을_돌려준다() throws Exception {
        given(pointQueryService.getBalance(USER_ID)).willReturn(new BalanceResponse(60_000, 0));

        charge("""
                  { "amount": 50000 }
                  """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.availableBalance").value(60_000))
                .andExpect(jsonPath("$.data.lockedBalance").value(0));

        then(pointService).should().charge(USER_ID, 50_000);
    }

    @Test
    void 금액이_없으면_400_INVALID_INPUT이고_서비스를_호출하지_않는다() throws Exception {
        charge("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("amount"));

        then(pointService).shouldHaveNoInteractions();
        then(pointQueryService).shouldHaveNoInteractions();
    }

    @Test
    void 서비스가_CHARGE_AMOUNT_INVALID를_던지면_400이고_잔액을_조회하지_않는다() throws Exception {
        // 서비스가 목이라 금액 검사를 하지 않는다. 예외를 직접 지정해서 응답 변환만 확인한다
        willThrow(new BusinessException(PointErrorCode.CHARGE_AMOUNT_INVALID))
                .given(pointService).charge(USER_ID, 0);

        charge("""
                { "amount": 0 }
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("CHARGE_AMOUNT_INVALID"));

        then(pointQueryService).shouldHaveNoInteractions();
    }

    @Test
    void 토큰_없이_충전하면_401이고_서비스를_호출하지_않는다() throws Exception {
        mockMvc.perform(post("/api/users/me/charge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "amount": 50000 }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));

        then(pointService).shouldHaveNoInteractions();
    }
}
