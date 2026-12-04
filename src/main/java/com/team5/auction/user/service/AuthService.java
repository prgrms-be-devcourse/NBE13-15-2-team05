package com.team5.auction.user.service;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.RefreshTokenStore;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.dto.*;
import com.team5.auction.user.event.UserWithdrawnEvent;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenStore refreshTokenStore;
    private final WithdrawalChecker withdrawalChecker;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public SignupResponse signup(SignupRequest request){

        // 이메일 중복 검사
        if(userRepository.findByEmail(request.email()).isPresent()){
            throw new BusinessException(UserErrorCode.EMAIL_DUPLICATED);
        }

        // 닉네임 중복 검사
        if(userRepository.findByNickname(request.nickname()).isPresent()){
            throw new BusinessException(UserErrorCode.NICKNAME_DUPLICATED);
        }

        User user = User.createUser(request.email(), passwordEncoder.encode(request.password()),
                request.nickname(), request.phone());

        try {
            return SignupResponse.from(userRepository.save(user));
        } catch (DataIntegrityViolationException ex) {
            // 가입이 동시에 들어왔을 때, 두 요청 중 하나가 DB 유니크 제약에 걸린 경우
            throw new BusinessException(UserErrorCode.EMAIL_DUPLICATED, "이미 사용 중인 이메일 또는 닉네임입니다.");
        }

    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request){

        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(UserErrorCode.LOGIN_FAILED);
        }

        User user = userRepository.findByEmail(request.email())
                .orElseThrow(()-> new BusinessException(UserErrorCode.LOGIN_FAILED));

        if(!passwordEncoder.matches(request.password(), user.getPassword())){
            throw new BusinessException(UserErrorCode.LOGIN_FAILED);
        }
        return issueTokens(user);
    }

    @Transactional(readOnly = true)
    public TokenResponse reissue(String refreshToken){
        Long userId;
        try {
            userId = jwtTokenProvider.parseRefresh(refreshToken);
        } catch(BusinessException ex){
            throw new BusinessException(UserErrorCode.REFRESH_TOKEN_INVALID);
        }

        // 레디스에 저장된 리프레시 토큰의 유저 아이디를 받음. 없으면 재발급에 쓴 토큰이거나 로그아웃
        Long storedUserId = refreshTokenStore.consume(refreshToken)
                .orElseThrow(() -> new BusinessException(UserErrorCode.REFRESH_TOKEN_INVALID));

        // 레디스에 저장된 유저 아이디와 맞지 않으면 거절
        if(!userId.equals(storedUserId)){
            throw new BusinessException(UserErrorCode.REFRESH_TOKEN_INVALID);
        }

        User user = userRepository.findById(userId)
                .orElseThrow(()-> new BusinessException(UserErrorCode.REFRESH_TOKEN_INVALID));

        // 탈퇴 회원은 토큰 재발급 불가. 다른 기기에서 재발급 요청을 막음, consume으로 원래 리프레시는 삭제
        if(user.isWithdrawn()){
            throw new BusinessException(UserErrorCode.USER_WITHDRAWN);
        }

        return issueTokens(user);
    }

    @Transactional(readOnly = true)
    public boolean checkEmail(String email){
        // 이메일 중복 확인. 없는 경우 이메일 사용 가능
        return userRepository.findByEmail(email).isEmpty();
    }

    @Transactional(readOnly = true)
    public boolean checkNickname(String nickname, Long userId){
        User user = userRepository.findByNickname(nickname).orElse(null);
        // 닉네임 중복 환인. 없는 경우와 로그인 사용자의 현재 닉네임이면 true
        if(user==null){
            return true;
        }
        return user.getId().equals(userId);
    }

    @Transactional
    public void withdraw(Long userId, WithdrawRequest request, String refreshToken){
        // 회원을 잠금. 탈퇴 사이에 같은 회원의 입찰이 끼어 포인트가 묶이는 것을 막는다
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(()-> new BusinessException(UserErrorCode.USER_NOT_FOUND));

        // 액세스 토큰이 남아있는 탈퇴 회원이 또 탈퇴했을 경우
        if(user.isWithdrawn()){
            throw new BusinessException(UserErrorCode.USER_WITHDRAWN);
        }

        // 비밀번호 확인
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(UserErrorCode.PASSWORD_MISMATCH);
        }
        if(!passwordEncoder.matches(request.password(), user.getPassword())){
            throw new BusinessException(UserErrorCode.PASSWORD_MISMATCH);
        }

        withdrawalChecker.validateWithdrawable(user);

        // 상태 변경 + 익명화
        user.withdraw(LocalDateTime.now(clock));

        // 요청 쿠키의 리프레시 토큰 삭제
        refreshTokenStore.delete(refreshToken);

        // 인벤트 발행
        eventPublisher.publishEvent(new UserWithdrawnEvent(user.getId()));
    }

    // 레디스에서 리프레시 토큰을 지움
    public void logout(String refreshToken) {
        refreshTokenStore.delete(refreshToken);
    }

    private TokenResponse issueTokens(User user){
        LoginUser loginUser = new LoginUser(user.getId(), user.getRole());

        String accessToken = jwtTokenProvider.createAccessToken(loginUser);
        String refreshToken = jwtTokenProvider.createRefreshToken(user.getId());

        refreshTokenStore.save(refreshToken, user.getId());

        return new TokenResponse(
                accessToken,
                refreshToken,
                jwtTokenProvider.getAccessSeconds()
        );
    }
}
