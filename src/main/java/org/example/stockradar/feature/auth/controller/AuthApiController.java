package org.example.stockradar.feature.auth.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.EmailCodeRequest;
import org.example.stockradar.feature.auth.dto.EmailVerifyRequest;
import org.example.stockradar.feature.auth.dto.LoginRequest;
import org.example.stockradar.feature.auth.dto.SmsCodeRequest;
import org.example.stockradar.feature.auth.dto.SmsVerifyRequest;
import org.example.stockradar.feature.auth.dto.ViewResponseDto;
import org.example.stockradar.feature.auth.jwt.AuthCookieManager;
import org.example.stockradar.feature.auth.service.AuthService;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.auth.service.EmailVerificationService;
import org.example.stockradar.feature.auth.service.PhoneVerificationService;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** 인증 JSON API (ADR 0008). 인증은 HttpOnly 쿠키(ACCESS_TOKEN, SESSION_ID)로 주고받고 본문에 토큰을 싣지 않는다 */
@Tag(name = "인증", description = "로그인·로그아웃과 가입용 SMS·메일 인증번호 (공개)")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthApiController {

    private final CustomUserDetailsService customUserDetailsService;
    private final AuthCookieManager authCookieManager;
    private final AuthService authService;
    private final PhoneVerificationService phoneVerificationService;
    private final EmailVerificationService emailVerificationService;

    /** 로그인 여부와 권한. 비로그인은 401이 아니라 role=GUEST로 돌려준다 (화면이 메뉴를 바꾸는 데 쓴다) */
    @Operation(summary = "로그인 여부와 권한 (비로그인은 GUEST)")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<ViewResponseDto>> me(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.ok(ApiResponse.ok(ViewResponseDto.builder().role("GUEST").build()));
        }
        String memberId = authentication.getName();
        return ResponseEntity.ok(ApiResponse.ok(ViewResponseDto.builder()
                .memberId(memberId)
                .role(customUserDetailsService.getMemberRole(memberId))
                .build()));
    }

    /** 성공하면 쿠키를 붙이고 /me와 같은 형태로 회원 요약을 돌려준다 */
    @Operation(summary = "로그인 (성공하면 인증 쿠키 발급)")
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<ViewResponseDto>> login(@Valid @RequestBody LoginRequest request,
                                                              HttpServletRequest httpRequest, HttpServletResponse response) {
        AuthService.LoginResult result = authService.login(request.memberId(), request.memberPw(), request.rememberMe(), httpRequest.getRemoteAddr());
        authCookieManager.addLoginCookies(response, result.accessToken(), result.sessionId(), request.rememberMe());
        return ResponseEntity.ok(ApiResponse.ok(ViewResponseDto.builder()
                .memberId(result.memberId()).role(result.role()).build()));
    }

    /** 로그인하지 않았어도 쿠키만 지우고 성공 */
    @Operation(summary = "로그아웃 (인증 쿠키 삭제)")
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@CookieValue(value = "SESSION_ID", required = false) String sessionId,
                                                    HttpServletResponse response) {
        authService.logout(sessionId);
        authCookieManager.deleteCookie(response, AuthCookieManager.SESSION_ID);
        authCookieManager.deleteCookie(response, AuthCookieManager.ACCESS_TOKEN);
        return ResponseEntity.ok(ApiResponse.ok(null, "로그아웃되었습니다."));
    }

    /** 회원가입용 인증번호 발송 (3분 유효) */
    @Operation(summary = "가입용 SMS 인증번호 발송 (3분 유효)")
    @PostMapping("/sms-codes")
    public ResponseEntity<ApiResponse<Void>> sendSmsCode(@Valid @RequestBody SmsCodeRequest request, HttpServletRequest httpRequest) {
        phoneVerificationService.sendCode(request.phone(), httpRequest.getRemoteAddr());
        return ResponseEntity.ok(ApiResponse.ok(null, "인증번호를 전송했습니다. (3분 내 입력)"));
    }

    /** 맞으면 이 번호로 10분 안에 가입할 수 있다 */
    @Operation(summary = "SMS 인증번호 확인")
    @PostMapping("/sms-codes/verify")
    public ResponseEntity<ApiResponse<Void>> verifySmsCode(@Valid @RequestBody SmsVerifyRequest request) {
        phoneVerificationService.verify(request.phone(), request.code());
        return ResponseEntity.ok(ApiResponse.ok(null, "휴대폰 인증이 완료되었습니다."));
    }

    /** 회원가입용 이메일 인증번호 발송 (10분 유효, #82) */
    @Operation(summary = "가입용 메일 인증번호 발송 (10분 유효)")
    @PostMapping("/email-codes")
    public ResponseEntity<ApiResponse<Void>> sendEmailCode(@Valid @RequestBody EmailCodeRequest request, HttpServletRequest httpRequest) {
        emailVerificationService.sendCode(request.email(), httpRequest.getRemoteAddr());
        return ResponseEntity.ok(ApiResponse.ok(null, "인증번호를 메일로 보냈습니다. (10분 내 입력)"));
    }

    /** 맞으면 이 이메일로 10분 안에 가입할 수 있다 */
    @Operation(summary = "메일 인증번호 확인")
    @PostMapping("/email-codes/verify")
    public ResponseEntity<ApiResponse<Void>> verifyEmailCode(@Valid @RequestBody EmailVerifyRequest request) {
        emailVerificationService.verify(request.email(), request.code());
        return ResponseEntity.ok(ApiResponse.ok(null, "이메일 인증이 완료되었습니다."));
    }
}
