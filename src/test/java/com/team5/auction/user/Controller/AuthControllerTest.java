package com.team5.auction.user.Controller;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.*;
import com.team5.auction.user.controller.AuthController;
import com.team5.auction.user.domain.Role;
import com.team5.auction.user.dto.SignupResponse;
import com.team5.auction.user.dto.TokenResponse;
import com.team5.auction.user.dto.WithdrawRequest;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.service.AuthService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * AuthController 슬라이스 테스트.
 * 서비스는 가짜로 두고, refresh 토큰이 본문이 아닌 HttpOnly 쿠키로 오가는지 확인합니다.
 */
@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, CookieAuthWriter.class})
class AuthControllerTest {

    private static final long REFRESH_SECONDS = 1_209_600;

    private static final String WITHDRAW_BODY = """
            { "password": "password123" }
            """;

    /** 필터가 이 토큰을 7번 회원으로 인식하도록 설정합니다. */
    private void givenLoggedIn() {
        given(jwtTokenProvider.parse("access-token")).willReturn(new LoginUser(7L, Role.USER));
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    // 필터와 CookieAuthWriter가 필요로 합니다.
    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    private final TokenResponse tokens = new TokenResponse("access-token", "refresh-token", 1800L);

    @BeforeEach
    void setUp() {
        // 쿠키의 Max-Age로 쓰입니다. 설정하지 않으면 0이 되어 삭제 쿠키처럼 보입니다.
        given(jwtTokenProvider.getRefreshSeconds()).willReturn(REFRESH_SECONDS);
    }

    // ===== 회원가입 =====

    private static final String SIGNUP_BODY = """
            {
              "email": "user@test.com",
              "password": "password123",
              "nickname": "경매왕",
              "phone": "010-1234-5678"
            }
            """;

    @Test
    void 토큰_없이_가입하면_201과_userId() throws Exception {
        given(authService.signup(any())).willReturn(new SignupResponse(1L));

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SIGNUP_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.userId").value(1));
    }

    @Test
    void 이메일_형식이_틀리면_400_INVALID_INPUT() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SIGNUP_BODY.replace("user@test.com", "not-an-email")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("email"));

        then(authService).should(never()).signup(any());
    }

    @Test
    void 가입_중복이면_409_EMAIL_DUPLICATED() throws Exception {
        given(authService.signup(any())).willThrow(new BusinessException(UserErrorCode.EMAIL_DUPLICATED));

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SIGNUP_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EMAIL_DUPLICATED"));
    }

    // ===== 로그인 =====

    private static final String LOGIN_BODY = """
            { "email": "user@test.com", "password": "password123" }
            """;

    @Test
    void 로그인하면_본문에는_액세스_토큰만_refresh는_HttpOnly_쿠키로_준다() throws Exception {
        given(authService.login(any())).willReturn(tokens);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("access-token"))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresIn").value(1800))
                // refresh 토큰이 본문에 노출되면 HttpOnly로 숨긴 의미가 없습니다.
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refreshToken=refresh-token"),
                        containsString("HttpOnly"),
                        containsString("Path=/api/auth"),
                        containsString("Max-Age=" + REFRESH_SECONDS),
                        containsString("SameSite=Lax"))));
    }

    @Test
    void 이메일이나_비밀번호가_비어_있으면_400_서비스를_호출하지_않는다() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "email": "", "password": "" }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        then(authService).should(never()).login(any());
    }

    @Test
    void 로그인에_실패하면_401_LOGIN_FAILED_쿠키를_쓰지_않는다() throws Exception {
        given(authService.login(any())).willThrow(new BusinessException(UserErrorCode.LOGIN_FAILED));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("LOGIN_FAILED"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    // ===== 재발급 =====

    @Test
    void 쿠키의_refresh_토큰으로_재발급하면_새_액세스_토큰과_새_refresh_쿠키를_준다() throws Exception {
        given(authService.reissue("old-refresh"))
                .willReturn(new TokenResponse("new-access", "new-refresh", 1800L));

        mockMvc.perform(post("/api/auth/reissue")
                        .cookie(new Cookie(CookieAuthWriter.REFRESH, "old-refresh")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("new-access"))
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refreshToken=new-refresh"),
                        containsString("HttpOnly"),
                        containsString("Path=/api/auth"))));

        // 요청 본문이 아니라 쿠키의 값이 서비스로 전달되어야 합니다.
        then(authService).should().reissue("old-refresh");
    }

    @Test
    void 쿠키가_없으면_null로_서비스를_호출하고_401_REFRESH_TOKEN_INVALID() throws Exception {
        given(authService.reissue(null))
                .willThrow(new BusinessException(UserErrorCode.REFRESH_TOKEN_INVALID));

        mockMvc.perform(post("/api/auth/reissue"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("REFRESH_TOKEN_INVALID"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        then(authService).should().reissue(null);
    }

    // ===== 로그아웃 =====

    @Test
    void 로그아웃하면_쿠키의_refresh_토큰을_서비스에_넘기고_204로_쿠키를_지운다() throws Exception {
        // 액세스 토큰 없이도(만료된 상태에서도) 호출할 수 있어야 합니다.
        mockMvc.perform(post("/api/auth/logout")
                        .cookie(new Cookie(CookieAuthWriter.REFRESH, "refresh-token")))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refreshToken="),
                        containsString("Max-Age=0"),
                        // 이름·Path가 저장된 쿠키와 같아야 브라우저가 지웁니다.
                        containsString("Path=/api/auth"))));

        // 서버(Redis)에서도 폐기하도록 쿠키 값이 서비스로 전달되어야 합니다.
        then(authService).should().logout("refresh-token");
    }

    @Test
    void 쿠키가_없어도_로그아웃은_204이고_삭제_쿠키를_보낸다() throws Exception {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        then(authService).should().logout(null);
    }

    // ===== 이메일·닉네임 중복 확인 (R-70~R-72) =====

    @Test
    void 토큰_없이_이메일_중복을_확인하면_200과_available() throws Exception {
        given(authService.checkEmail("user@test.com")).willReturn(false);

        mockMvc.perform(get("/api/auth/check-email").param("email", "user@test.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.available").value(false));
    }

    @Test
    void 이메일_형식이_틀리면_400_INVALID_INPUT_서비스를_호출하지_않는다() throws Exception {
        mockMvc.perform(get("/api/auth/check-email").param("email", "not-an-email"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("email"));

        then(authService).should(never()).checkEmail(anyString());
    }

    @Test
    void 이메일_파라미터가_없으면_400() throws Exception {
        mockMvc.perform(get("/api/auth/check-email"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void 토큰_없이_닉네임을_확인하면_userId는_null로_서비스에_전달된다() throws Exception {
        // 비로그인(회원가입 화면)이 이 API의 가장 흔한 사용 경우라 500이 나면 안 된다
        given(authService.checkNickname(eq("경매왕"), isNull())).willReturn(false);

        mockMvc.perform(get("/api/auth/check-nickname").param("nickname", "경매왕"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available").value(false));

        then(authService).should().checkNickname(eq("경매왕"), isNull());
    }

    @Test
    void 토큰이_있으면_토큰의_userId가_서비스에_전달된다() throws Exception {
        // R-72: 로그인 사용자는 자기 현재 닉네임을 넣으면 available: true
        given(jwtTokenProvider.parse("access-token")).willReturn(new LoginUser(7L, Role.USER));
        given(authService.checkNickname("경매왕", 7L)).willReturn(true);

        mockMvc.perform(get("/api/auth/check-nickname").param("nickname", "경매왕")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer access-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available").value(true));

        then(authService).should().checkNickname("경매왕", 7L);
    }

    @Test
    void 닉네임이_2자_미만이면_400() throws Exception {
        mockMvc.perform(get("/api/auth/check-nickname").param("nickname", "a"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("nickname"));

        then(authService).should(never()).checkNickname(any(), any());
    }

    @Test
    void withdrawn_으로_시작하는_닉네임은_400() throws Exception {
        // 가입 DTO와 같은 예약 닉네임 규칙 (R-70, R-76)
        mockMvc.perform(get("/api/auth/check-nickname").param("nickname", "withdrawn_1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("nickname"));
    }

    @Test
    void 토큰_없이_탈퇴하면_401_서비스를_호출하지_않는다() throws Exception {
        // /api/auth/** permitAll보다 위에 authenticated 규칙이 있어야 통과하는 테스트입니다.
        // 규칙이 빠지면 loginUser가 null이 되어 500이 납니다.
        mockMvc.perform(post("/api/auth/withdraw")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WITHDRAW_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));

        then(authService).should(never()).withdraw(any(), any(), any());
    }

    @Test
    void 탈퇴하면_204이고_refresh_쿠키를_지운다() throws Exception {
        givenLoggedIn();

        mockMvc.perform(post("/api/auth/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer access-token")
                        .cookie(new Cookie(CookieAuthWriter.REFRESH, "refresh-token"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WITHDRAW_BODY))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refreshToken="),
                        containsString("Max-Age=0"),
                        containsString("Path=/api/auth"))));
    }

    @Test
    void 토큰의_userId와_비밀번호와_쿠키의_refresh_토큰이_서비스에_전달된다() throws Exception {
        givenLoggedIn();

        mockMvc.perform(post("/api/auth/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer access-token")
                        .cookie(new Cookie(CookieAuthWriter.REFRESH, "refresh-token"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WITHDRAW_BODY))
                .andExpect(status().isNoContent());

        // 탈퇴 대상은 요청 본문이 아니라 토큰에서 정해져야 합니다.
        then(authService).should().withdraw(
                eq(7L),
                argThat((WithdrawRequest request) -> request.password().equals("password123")),
                eq("refresh-token"));
    }

    @Test
    void refresh_쿠키가_없으면_null로_서비스를_호출하고_204() throws Exception {
        givenLoggedIn();

        mockMvc.perform(post("/api/auth/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer access-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WITHDRAW_BODY))
                .andExpect(status().isNoContent());

        then(authService).should().withdraw(eq(7L), any(WithdrawRequest.class), isNull());
    }

    @Test
    void 비밀번호가_비어_있으면_400_서비스를_호출하지_않는다() throws Exception {
        givenLoggedIn();

        mockMvc.perform(post("/api/auth/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer access-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "password": "" }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("password"));

        then(authService).should(never()).withdraw(any(), any(), any());
    }

    @Test
    void 비밀번호가_틀리면_400_PASSWORD_MISMATCH_쿠키를_지우지_않는다() throws Exception {
        // 탈퇴에 실패했는데 refresh 쿠키만 지워지면, 액세스 토큰 만료와 함께 로그아웃돼 버립니다.
        // 컨트롤러에서 서비스 호출 → clearRefresh 순서인지 확인하는 테스트입니다.
        givenLoggedIn();
        willThrow(new BusinessException(UserErrorCode.PASSWORD_MISMATCH))
                .given(authService).withdraw(eq(7L), any(), any());

        mockMvc.perform(post("/api/auth/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer access-token")
                        .cookie(new Cookie(CookieAuthWriter.REFRESH, "refresh-token"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WITHDRAW_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PASSWORD_MISMATCH"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void 탈퇴할_수_없는_상태면_409_쿠키를_지우지_않는다() throws Exception {
        givenLoggedIn();
        willThrow(new BusinessException(UserErrorCode.WITHDRAW_ACTIVE_AUCTION))
                .given(authService).withdraw(eq(7L), any(), any());

        mockMvc.perform(post("/api/auth/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer access-token")
                        .cookie(new Cookie(CookieAuthWriter.REFRESH, "refresh-token"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WITHDRAW_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("WITHDRAW_ACTIVE_AUCTION"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void 이미_탈퇴한_회원의_남은_토큰으로_요청하면_401_USER_WITHDRAWN() throws Exception {
        // 액세스 토큰은 탈퇴 후에도 만료 전까지 서명상 유효합니다. 막는 건 서비스의 몫입니다. (R-78)
        givenLoggedIn();
        willThrow(new BusinessException(UserErrorCode.USER_WITHDRAWN))
                .given(authService).withdraw(eq(7L), any(), any());

        mockMvc.perform(post("/api/auth/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer access-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WITHDRAW_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("USER_WITHDRAWN"));
    }
}