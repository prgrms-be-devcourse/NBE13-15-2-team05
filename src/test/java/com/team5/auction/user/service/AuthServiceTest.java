package com.team5.auction.user.service;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.exception.CommonErrorCode;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.RefreshTokenStore;
import com.team5.auction.user.domain.Role;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.dto.*;
import com.team5.auction.user.event.UserWithdrawnEvent;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.repository.UserRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private WithdrawalChecker withdrawalChecker;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    /**
     * 진짜 시계 대신 고정된 시계를 넣습니다. @Spy로 두면 @InjectMocks가 생성자에 이 객체를 넣어줍니다.
     * 서울 시간 2026-12-03 10:00:00 으로 고정 → withdrawnAt이 정확히 이 값인지 확인할 수 있습니다.
     */
    @Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-12-03T01:00:00Z"), ZoneId.of("Asia/Seoul"));

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 10, 0, 0);

    private static final Long USER_ID = 7L;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private RefreshTokenStore refreshTokenStore;

    @InjectMocks
    private AuthService authService;

    /** DB에 저장된 회원을 흉내. id와 role은 DB 값이라고 가정하고 직접 넣습니다. */
    private User storedUser(Role role) {
        User user = User.createUser("user@test.com", "{bcrypt}encoded", "경매왕", "010-1234-5678");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        ReflectionTestUtils.setField(user, "role", role);
        return user;
    }

    /** provider가 토큰 두 개와 만료 시간을 돌려주도록 설정합니다. */
    private void givenTokensIssuedFor(Role role, String access, String refresh) {
        given(jwtTokenProvider.createAccessToken(new LoginUser(USER_ID, role))).willReturn(access);
        given(jwtTokenProvider.createRefreshToken(USER_ID)).willReturn(refresh);
        given(jwtTokenProvider.getAccessSeconds()).willReturn(1800L);
    }

    /** 새 토큰을 하나도 발급·저장하지 않았는지 확인합니다. */
    private void thenNoTokenIssued() {
        then(jwtTokenProvider).should(never()).createAccessToken(any());
        then(jwtTokenProvider).should(never()).createRefreshToken(any());
        then(refreshTokenStore).should(never()).save(any(), any());
    }

    // ===== 회원가입 =====

    private final SignupRequest signupRequest =
            new SignupRequest("user@test.com", "password123", "경매왕", "010-1234-5678");

    @Test
    void 가입하면_USER_잔액0_배송지없음으로_암호화된_비밀번호와_함께_저장된다() {
        given(userRepository.findByEmail("user@test.com")).willReturn(Optional.empty());
        given(userRepository.findByNickname("경매왕")).willReturn(Optional.empty());
        given(passwordEncoder.encode("password123")).willReturn("{bcrypt}encoded");
        given(userRepository.save(any(User.class))).willAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 1L); // DB가 id를 붙여주는 것을 흉내
            return saved;
        });

        SignupResponse response = authService.signup(signupRequest);

        assertThat(response.userId()).isEqualTo(1L);
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        then(userRepository).should().save(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getPassword()).isEqualTo("{bcrypt}encoded");
        assertThat(saved.getRole()).isEqualTo(Role.USER);
        assertThat(saved.getAvailableBalance()).isZero();
        assertThat(saved.hasAddress()).isFalse();
    }

    @Test
    void 이메일이_중복이면_EMAIL_DUPLICATED_저장하지_않는다() {
        given(userRepository.findByEmail("user@test.com")).willReturn(Optional.of(storedUser(Role.USER)));

        assertErrorCode(() -> authService.signup(signupRequest), UserErrorCode.EMAIL_DUPLICATED);
        then(userRepository).should(never()).save(any());
    }

    @Test
    void 닉네임이_중복이면_NICKNAME_DUPLICATED_저장하지_않는다() {
        given(userRepository.findByEmail("user@test.com")).willReturn(Optional.empty());
        given(userRepository.findByNickname("경매왕")).willReturn(Optional.of(storedUser(Role.USER)));

        assertErrorCode(() -> authService.signup(signupRequest), UserErrorCode.NICKNAME_DUPLICATED);
        then(userRepository).should(never()).save(any());
    }

    @Test
    void 동시_가입으로_유니크_제약에_걸리면_EMAIL_DUPLICATED() {
        given(userRepository.findByEmail("user@test.com")).willReturn(Optional.empty());
        given(userRepository.findByNickname("경매왕")).willReturn(Optional.empty());
        given(passwordEncoder.encode(any())).willReturn("{bcrypt}encoded");
        given(userRepository.save(any(User.class))).willThrow(new DataIntegrityViolationException("duplicate"));

        assertErrorCode(() -> authService.signup(signupRequest), UserErrorCode.EMAIL_DUPLICATED);
    }

    // ===== 로그인 =====

    private final LoginRequest loginRequest = new LoginRequest("user@test.com", "password123");

    @Test
    void 로그인에_성공하면_DB의_id와_role로_토큰을_발급하고_refresh를_Redis에_저장한다() {
        given(userRepository.findByEmail("user@test.com")).willReturn(Optional.of(storedUser(Role.ADMIN)));
        given(passwordEncoder.matches("password123", "{bcrypt}encoded")).willReturn(true);
        givenTokensIssuedFor(Role.ADMIN, "access-token", "refresh-token");

        TokenResponse tokens = authService.login(loginRequest);

        assertThat(tokens.accessToken()).isEqualTo("access-token");
        assertThat(tokens.refreshToken()).isEqualTo("refresh-token");
        assertThat(tokens.accessExpiresIn()).isEqualTo(1800L);
        then(refreshTokenStore).should().save("refresh-token", USER_ID);
    }

    @Test
    void 이메일이_없으면_LOGIN_FAILED_토큰을_발급하지_않는다() {
        given(userRepository.findByEmail("user@test.com")).willReturn(Optional.empty());

        assertErrorCode(() -> authService.login(loginRequest), UserErrorCode.LOGIN_FAILED);
        thenNoTokenIssued();
    }

    @Test
    void 비밀번호가_틀리면_LOGIN_FAILED_토큰을_발급하지_않는다() {
        given(userRepository.findByEmail("user@test.com")).willReturn(Optional.of(storedUser(Role.USER)));
        given(passwordEncoder.matches("password123", "{bcrypt}encoded")).willReturn(false);

        assertErrorCode(() -> authService.login(loginRequest), UserErrorCode.LOGIN_FAILED);
        thenNoTokenIssued();
    }

    @Test
    void 비밀번호가_72바이트를_넘으면_조회하지_않고_LOGIN_FAILED() {
        String longPassword = "가".repeat(25); // 한글 25자 = UTF-8 75바이트

        assertErrorCode(() -> authService.login(new LoginRequest("user@test.com", longPassword)),
                UserErrorCode.LOGIN_FAILED);
        then(userRepository).should(never()).findByEmail(any());
    }

    // ===== 재발급 =====

    @Test
    void 재발급하면_이전_토큰을_소비하고_DB의_현재_role로_새_토큰을_발급해_저장한다() {
        given(jwtTokenProvider.parseRefresh("old-refresh")).willReturn(USER_ID);
        given(refreshTokenStore.consume("old-refresh")).willReturn(Optional.of(USER_ID));
        given(userRepository.findById(USER_ID)).willReturn(Optional.of(storedUser(Role.ADMIN)));
        givenTokensIssuedFor(Role.ADMIN, "new-access", "new-refresh");

        TokenResponse tokens = authService.reissue("old-refresh");

        assertThat(tokens.accessToken()).isEqualTo("new-access");
        assertThat(tokens.refreshToken()).isEqualTo("new-refresh");
        then(refreshTokenStore).should().consume("old-refresh");      // 이전 토큰 폐기 (회전)
        then(refreshTokenStore).should().save("new-refresh", USER_ID); // 새 토큰 저장
    }

    @Test
    void 서명이_잘못된_토큰은_Redis를_조회하지_않고_REFRESH_TOKEN_INVALID() {
        // 위조·만료·액세스 토큰 입력 등 provider가 거절하는 모든 경우
        given(jwtTokenProvider.parseRefresh("bad-token"))
                .willThrow(new BusinessException(CommonErrorCode.UNAUTHORIZED));

        assertErrorCode(() -> authService.reissue("bad-token"), UserErrorCode.REFRESH_TOKEN_INVALID);
        then(refreshTokenStore).should(never()).consume(any());
        thenNoTokenIssued();
    }

    @Test
    void refresh_쿠키가_없으면_REFRESH_TOKEN_INVALID() {
        // 컨트롤러는 쿠키가 없으면 null을 넘깁니다. 실제 provider는 null을 UNAUTHORIZED로 거절합니다.
        given(jwtTokenProvider.parseRefresh(null))
                .willThrow(new BusinessException(CommonErrorCode.UNAUTHORIZED));

        assertErrorCode(() -> authService.reissue(null), UserErrorCode.REFRESH_TOKEN_INVALID);
        then(refreshTokenStore).should(never()).consume(any());
    }

    @Test
    void Redis에_없는_토큰이면_REFRESH_TOKEN_INVALID_새_토큰을_발급하지_않는다() {
        // 이미 재발급에 쓴 토큰, 로그아웃한 토큰, TTL이 지난 토큰
        given(jwtTokenProvider.parseRefresh("used-refresh")).willReturn(USER_ID);
        given(refreshTokenStore.consume("used-refresh")).willReturn(Optional.empty());

        assertErrorCode(() -> authService.reissue("used-refresh"), UserErrorCode.REFRESH_TOKEN_INVALID);
        then(userRepository).should(never()).findById(any());
        thenNoTokenIssued();
    }

    @Test
    void 토큰의_회원과_Redis에_저장된_회원이_다르면_REFRESH_TOKEN_INVALID() {
        given(jwtTokenProvider.parseRefresh("old-refresh")).willReturn(USER_ID);
        given(refreshTokenStore.consume("old-refresh")).willReturn(Optional.of(99L));

        assertErrorCode(() -> authService.reissue("old-refresh"), UserErrorCode.REFRESH_TOKEN_INVALID);
        then(userRepository).should(never()).findById(any());
        thenNoTokenIssued();
    }

    @Test
    void 토큰_발급_후_회원이_없어졌으면_REFRESH_TOKEN_INVALID_토큰을_발급하지_않는다() {
        given(jwtTokenProvider.parseRefresh("old-refresh")).willReturn(USER_ID);
        given(refreshTokenStore.consume("old-refresh")).willReturn(Optional.of(USER_ID));
        given(userRepository.findById(USER_ID)).willReturn(Optional.empty());

        assertErrorCode(() -> authService.reissue("old-refresh"), UserErrorCode.REFRESH_TOKEN_INVALID);
        thenNoTokenIssued();
    }

    @Test
    void 탈퇴한_회원이면_재발급은_USER_WITHDRAWN_새_토큰을_발급하지_않는다() {
        // 다른 기기에 남은 refresh 토큰으로 재발급을 시도하는 상황 (R-78)
        User withdrawn = storedUser(Role.USER);
        withdrawn.withdraw(LocalDateTime.now());
        given(jwtTokenProvider.parseRefresh("other-device-refresh")).willReturn(USER_ID);
        given(refreshTokenStore.consume("other-device-refresh")).willReturn(Optional.of(USER_ID));
        given(userRepository.findById(USER_ID)).willReturn(Optional.of(withdrawn));

        assertErrorCode(() -> authService.reissue("other-device-refresh"), UserErrorCode.USER_WITHDRAWN);
        thenNoTokenIssued();
        // 막히면서 이 토큰은 Redis에서도 지워진다 (다시 보내면 REFRESH_TOKEN_INVALID)
        then(refreshTokenStore).should().consume("other-device-refresh");
    }

    @Test
    void 탈퇴하면_이메일이_익명화돼_원래_이메일로_로그인하면_LOGIN_FAILED() {
        // 로그인은 따로 처리하지 않는다. 익명화로 findByEmail이 회원을 찾지 못한다 (R-78)
        given(userRepository.findByEmail("user@test.com")).willReturn(Optional.empty());

        assertErrorCode(() -> authService.login(loginRequest), UserErrorCode.LOGIN_FAILED);
        thenNoTokenIssued();
    }

    // ===== 이메일·닉네임 중복 확인 (R-70~R-72) =====

    @Test
    void 가입된_이메일이면_사용할_수_없다() {
        given(userRepository.findByEmail("user@test.com")).willReturn(Optional.of(storedUser(Role.USER)));

        assertThat(authService.checkEmail("user@test.com")).isFalse();
    }

    @Test
    void 가입되지_않은_이메일이면_사용할_수_있다() {
        given(userRepository.findByEmail("new@test.com")).willReturn(Optional.empty());

        assertThat(authService.checkEmail("new@test.com")).isTrue();
    }

    @Test
    void 아무도_쓰지_않는_닉네임이면_로그인_여부와_상관없이_사용할_수_있다() {
        given(userRepository.findByNickname("새닉네임")).willReturn(Optional.empty());

        assertThat(authService.checkNickname("새닉네임", null)).isTrue();
        assertThat(authService.checkNickname("새닉네임", USER_ID)).isTrue();
    }

    @Test
    void 로그인한_사용자가_자기_현재_닉네임을_넣으면_사용할_수_있다() {
        // R-72: 내 정보 수정 화면에서 닉네임을 그대로 두고 확인해도 "사용 중"이 나오지 않아야 한다
        given(userRepository.findByNickname("경매왕")).willReturn(Optional.of(storedUser(Role.USER)));

        assertThat(authService.checkNickname("경매왕", USER_ID)).isTrue();
    }

    @Test
    void 다른_회원이_쓰는_닉네임이면_사용할_수_없다() {
        given(userRepository.findByNickname("경매왕")).willReturn(Optional.of(storedUser(Role.USER)));

        assertThat(authService.checkNickname("경매왕", 99L)).isFalse();
    }

    @Test
    void 비로그인이면_누군가_쓰는_닉네임은_사용할_수_없고_NPE가_나지_않는다() {
        // userId가 null이어도 user.getId().equals(null)은 false라 NPE 없이 끝난다 (500 방지)
        given(userRepository.findByNickname("경매왕")).willReturn(Optional.of(storedUser(Role.USER)));

        assertThat(authService.checkNickname("경매왕", null)).isFalse();
    }

    // ===== 로그아웃 =====

    @Test
    void 로그아웃하면_Redis에서_refresh_토큰을_지운다() {
        authService.logout("refresh-token");

        then(refreshTokenStore).should().delete("refresh-token");
    }

    @Test
    void 쿠키가_없어도_로그아웃은_예외_없이_끝난다() {
        // 빈 값 처리는 RefreshTokenStore.delete()가 담당합니다.
        assertThatCode(() -> authService.logout(null)).doesNotThrowAnyException();

        then(refreshTokenStore).should().delete(null);
    }

    private void assertErrorCode(ThrowingCallable call, UserErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }

    @Test
    void 탈퇴하면_상태가_바뀌고_개인정보가_익명화된다() {
        User user = givenWithdrawableUser();

        authService.withdraw(USER_ID, withdrawRequest, "refresh-token");

        assertThat(user.isWithdrawn()).isTrue();
        assertThat(user.getWithdrawnAt()).isEqualTo(NOW); // Clock 빈의 서울 시간 (계약서 1.5)
        assertThat(user.getEmail()).isEqualTo("withdrawn_7");
        assertThat(user.getNickname()).isEqualTo("withdrawn_7");
        assertThat(user.getPhone()).isNull();
        assertThat(user.hasAddress()).isFalse();
        assertThat(user.displayName()).isEqualTo(User.WITHDRAWN_DISPLAY_NAME);
    }

    @Test
    void 탈퇴하면_잠금_조회를_쓰고_탈퇴_가능_여부를_검사한다() {
        // 탈퇴 중에 같은 회원의 입찰이 끼어들지 못하도록 잠금 조회를 써야 합니다.
        User user = givenWithdrawableUser();

        authService.withdraw(USER_ID, withdrawRequest, "refresh-token");

        then(userRepository).should().findByIdForUpdate(USER_ID);
        then(userRepository).should(never()).findById(any());
        then(withdrawalChecker).should().validateWithdrawable(user);
    }

    @Test
    void 탈퇴하면_요청한_refresh_토큰을_지우고_UserWithdrawnEvent를_발행한다() {
        givenWithdrawableUser();

        authService.withdraw(USER_ID, withdrawRequest, "refresh-token");

        then(refreshTokenStore).should().delete("refresh-token");
        then(eventPublisher).should().publishEvent(new UserWithdrawnEvent(USER_ID));
    }

    @Test
    void refresh_쿠키가_없어도_탈퇴는_진행된다() {
        // 빈 값 처리는 RefreshTokenStore.delete()가 담당합니다.
        User user = givenWithdrawableUser();

        authService.withdraw(USER_ID, withdrawRequest, null);

        assertThat(user.isWithdrawn()).isTrue();
        then(refreshTokenStore).should().delete(null);
        then(eventPublisher).should().publishEvent(new UserWithdrawnEvent(USER_ID));
    }

    @Test
    void 회원이_없으면_USER_NOT_FOUND() {
        given(userRepository.findByIdForUpdate(USER_ID)).willReturn(Optional.empty());

        assertErrorCode(() -> authService.withdraw(USER_ID, withdrawRequest, "refresh-token"),
                UserErrorCode.USER_NOT_FOUND);
        then(withdrawalChecker).should(never()).validateWithdrawable(any());
    }

    @Test
    void 이미_탈퇴한_회원이면_USER_WITHDRAWN_비밀번호도_확인하지_않는다() {
        // 탈퇴 후에도 만료 전 액세스 토큰이 남아 있으면 다시 요청할 수 있습니다. (R-78)
        User withdrawn = storedUser(Role.USER);
        withdrawn.withdraw(NOW);
        given(userRepository.findByIdForUpdate(USER_ID)).willReturn(Optional.of(withdrawn));

        assertErrorCode(() -> authService.withdraw(USER_ID, withdrawRequest, "refresh-token"),
                UserErrorCode.USER_WITHDRAWN);
        then(passwordEncoder).should(never()).matches(any(), any());
        then(withdrawalChecker).should(never()).validateWithdrawable(any());
        then(eventPublisher).should(never()).publishEvent(any(UserWithdrawnEvent.class));
    }

    @Test
    void 비밀번호가_틀리면_PASSWORD_MISMATCH_탈퇴하지_않는다() {
        User user = storedUser(Role.USER);
        given(userRepository.findByIdForUpdate(USER_ID)).willReturn(Optional.of(user));
        given(passwordEncoder.matches("password123", "{bcrypt}encoded")).willReturn(false);

        assertErrorCode(() -> authService.withdraw(USER_ID, withdrawRequest, "refresh-token"),
                UserErrorCode.PASSWORD_MISMATCH);
        then(withdrawalChecker).should(never()).validateWithdrawable(any());
        thenNotWithdrawn(user);
    }

    @Test
    void 비밀번호가_72바이트를_넘으면_비교하지_않고_PASSWORD_MISMATCH() {
        // BCrypt는 72바이트 뒤를 무시하므로, 앞부분만 맞는 긴 비밀번호가 통과하지 않게 합니다.
        User user = storedUser(Role.USER);
        given(userRepository.findByIdForUpdate(USER_ID)).willReturn(Optional.of(user));
        String longPassword = "가".repeat(25); // 한글 25자 = UTF-8 75바이트

        assertErrorCode(() -> authService.withdraw(USER_ID, new WithdrawRequest(longPassword), "refresh-token"),
                UserErrorCode.PASSWORD_MISMATCH);
        then(passwordEncoder).should(never()).matches(any(), any());
        thenNotWithdrawn(user);
    }

    @Test
    void 탈퇴할_수_없는_상태면_checker의_예외가_그대로_나가고_탈퇴하지_않는다() {
        // 판매 중인 경매, 진행 중인 거래, 묶인 포인트 등 (R-74). 실제 검사는 WithdrawalCheckerImpl 담당
        User user = givenWithdrawableUser();
        willThrow(new BusinessException(UserErrorCode.WITHDRAW_ACTIVE_AUCTION))
                .given(withdrawalChecker).validateWithdrawable(user);

        assertErrorCode(() -> authService.withdraw(USER_ID, withdrawRequest, "refresh-token"),
                UserErrorCode.WITHDRAW_ACTIVE_AUCTION);
        thenNotWithdrawn(user);
    }


    private final WithdrawRequest withdrawRequest = new WithdrawRequest("password123");

    /** 잠금 조회로 회원을 찾고 비밀번호가 맞는 상황 */
    private User givenWithdrawableUser() {
        User user = storedUser(Role.USER);
        given(userRepository.findByIdForUpdate(USER_ID)).willReturn(Optional.of(user));
        given(passwordEncoder.matches("password123", "{bcrypt}encoded")).willReturn(true);
        return user;
    }

    /** 탈퇴 처리가 하나도 일어나지 않았는지 확인합니다. */
    private void thenNotWithdrawn(User user) {
        assertThat(user.isWithdrawn()).isFalse();
        assertThat(user.getEmail()).isEqualTo("user@test.com");
        then(refreshTokenStore).should(never()).delete(any());
        then(eventPublisher).should(never()).publishEvent(any(UserWithdrawnEvent.class));
    }
}
