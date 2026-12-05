package com.team5.auction.user.controller;

import com.team5.auction.common.response.ApiResponse;
import com.team5.auction.common.security.CookieAuthWriter;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.validation.ValidationPatterns;
import com.team5.auction.user.dto.*;
import com.team5.auction.user.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "인증")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final CookieAuthWriter cookieAuthWriter;

    @Operation(summary = "회원가입")
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SignupResponse> signup(@Valid @RequestBody SignupRequest request){
        return ApiResponse.ok(authService.signup(request));
    }

    @Operation(summary = "로그인")
    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(
            @Valid @RequestBody LoginRequest request, HttpServletResponse response){

        TokenResponse tokens = this.authService.login(request);
        this.cookieAuthWriter.writeRefresh(response, tokens.refreshToken());

        return ApiResponse.ok(LoginResponse.from(tokens));
    }

    @Operation(summary = "토큰 재발급")
    @PostMapping("/reissue")
    public ApiResponse<LoginResponse> reissue(
            @CookieValue(name = "refreshToken", required = false) String refreshToken,
            HttpServletResponse response){

        TokenResponse tokens = this.authService.reissue(refreshToken);
        this.cookieAuthWriter.writeRefresh(response, tokens.refreshToken());

        return ApiResponse.ok(LoginResponse.from(tokens));
    }

    @Operation(summary = "로그아웃")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(
            @CookieValue(name = "refreshToken", required = false) String refreshToken,
            HttpServletResponse response){

        this.authService.logout(refreshToken);
        this.cookieAuthWriter.clearRefresh(response);
    }

    @Operation(summary = "이메일 중복확인")
    @GetMapping("/check-email")
    public ApiResponse<AvailableResponse> checkEmail(
            @RequestParam
            @NotBlank(message = "이메일을 입력해주세요.")
            @Email(message = "이메일 형식에 맞지 않습니다.")
            @Size(max = 100, message = "이메일은 100자 이하여야 합니다.")
            String email){
        return ApiResponse.ok(AvailableResponse.of(authService.checkEmail(email)));
    }

    @Operation(summary = "닉네임 중복확인")
    @GetMapping("/check-nickname")
    public ApiResponse<AvailableResponse> checkNickname(
            @RequestParam
            @NotBlank(message = "닉네임을 입력해주세요.")
            @Size(min = 2, max = 30, message = "닉네임은 2자 이상 30자 이하여야 합니다.")
            @Pattern(regexp = ValidationPatterns.WITHDRAWN_NICKNAME,
                    message = ValidationPatterns.WITHDRAWN_NICKNAME_MESSAGE)
            String nickname, @AuthenticationPrincipal LoginUser loginUser){
        Long userId = loginUser==null ? null : loginUser.id();
        return ApiResponse.ok(AvailableResponse.of(authService.checkNickname(nickname, userId)));
    }

    @Operation(summary = "회원탈퇴")
    @PostMapping("/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody WithdrawRequest request,
            @CookieValue(name = "refreshToken", required = false) String refreshToken,
            HttpServletResponse response
            ){
        this.authService.withdraw(loginUser.id(), request, refreshToken);
        this.cookieAuthWriter.clearRefresh(response);
    }

}
