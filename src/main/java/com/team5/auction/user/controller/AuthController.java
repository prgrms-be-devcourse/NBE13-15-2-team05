package com.team5.auction.user.controller;

import com.team5.auction.common.response.ApiResponse;
import com.team5.auction.common.security.CookieAuthWriter;
import com.team5.auction.user.dto.TokenResponse;
import com.team5.auction.user.dto.LoginRequest;
import com.team5.auction.user.dto.LoginResponse;
import com.team5.auction.user.dto.SignupRequest;
import com.team5.auction.user.dto.SignupResponse;
import com.team5.auction.user.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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
}
