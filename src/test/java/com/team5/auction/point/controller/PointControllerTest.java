package com.team5.auction.point.controller;

import com.team5.auction.common.entity.RefType;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.SecurityConfig;
import com.team5.auction.common.security.SecurityErrorHandler;
import com.team5.auction.point.domain.BalanceHistoryType;
import com.team5.auction.point.dto.BalanceHistoryResponse;
import com.team5.auction.point.dto.BalanceResponse;
import com.team5.auction.point.exception.PointErrorCode;
import com.team5.auction.point.service.PointQueryService;
import com.team5.auction.point.service.PointService;
import com.team5.auction.user.domain.Role;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** PointController 슬라이스 테스트 (R-22, R-23). 실제 토큰으로 요청하고, 서비스는 목으로 둔다 */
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

    // ===== 변동 내역 조회 =====

    @Test
    void 변동_내역을_조회하면_토큰의_userId로_최신순_20건씩_조회해_PageResponse로_돌려준다() throws Exception {
        BalanceHistoryResponse history = new BalanceHistoryResponse(3L, BalanceHistoryType.BID_LOCK, 12_000,
                88_000, 12_000, RefType.AUCTION, 10L, LocalDateTime.of(2026, 11, 30, 10, 0, 1));
        given(pointQueryService.getBalanceHistories(eq(USER_ID), any(), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(history), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/users/me/balance-histories")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content[0].id").value(3))
                .andExpect(jsonPath("$.data.content[0].type").value("BID_LOCK"))
                .andExpect(jsonPath("$.data.content[0].amount").value(12_000))
                .andExpect(jsonPath("$.data.content[0].availableAfter").value(88_000))
                .andExpect(jsonPath("$.data.content[0].lockedAfter").value(12_000))
                .andExpect(jsonPath("$.data.content[0].refType").value("AUCTION"))
                .andExpect(jsonPath("$.data.content[0].refId").value(10))
                .andExpect(jsonPath("$.data.content[0].createdAt").value("2026-11-30T10:00:01"))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.hasNext").value(false));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        then(pointQueryService).should().getBalanceHistories(eq(USER_ID), any(), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "id"));
    }

    @Test
    void page와_size를_주면_그_값으로_조회한다() throws Exception {
        given(pointQueryService.getBalanceHistories(eq(USER_ID), any(), any(Pageable.class)))
                .willReturn(Page.empty());

        mockMvc.perform(get("/api/users/me/balance-histories")
                        .param("page", "2")
                        .param("size", "5")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        then(pointQueryService).should().getBalanceHistories(eq(USER_ID), any(), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
    }

    @Test
    void type을_주면_그_유형으로_조회한다() throws Exception {
        given(pointQueryService.getBalanceHistories(eq(USER_ID), any(), any(Pageable.class)))
                .willReturn(Page.empty());

        mockMvc.perform(get("/api/users/me/balance-histories")
                        .param("type", "CHARGE")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk());

        then(pointQueryService).should()
                .getBalanceHistories(eq(USER_ID), eq(BalanceHistoryType.CHARGE), any(Pageable.class));
    }

    @Test
    void 없는_유형이면_400_INVALID_INPUT이고_서비스를_호출하지_않는다() throws Exception {
        mockMvc.perform(get("/api/users/me/balance-histories")
                        .param("type", "NOPE")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("type"));

        then(pointQueryService).shouldHaveNoInteractions();
    }

    @Test
    void 토큰_없이_변동_내역을_조회하면_401이고_서비스를_호출하지_않는다() throws Exception {
        mockMvc.perform(get("/api/users/me/balance-histories"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));

        then(pointQueryService).shouldHaveNoInteractions();
    }
}
