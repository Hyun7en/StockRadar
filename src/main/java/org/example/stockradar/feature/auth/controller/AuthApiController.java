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
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.feature.auth.session.SessionAuthenticationFilter;
import org.example.stockradar.feature.auth.service.AuthService;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.auth.service.EmailVerificationService;
import org.example.stockradar.feature.auth.service.PhoneVerificationService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** 인증 JSON API (ADR 0008). 로그인은 HttpOnly 쿠키(SESSION_ID)로 유지하고 본문에 싣지 않는다 (ADR 0019) */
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

    /**
     * 로그인 여부, 닉네임, 권한. 비로그인은 401이 아니라 role=GUEST로 돌려준다 (화면이 메뉴를 바꾸는 데 쓴다).
     * 세션을 확인하지 못했으면 GUEST가 아니라 503이다. 로그아웃된 것으로 보이면 안 되기 때문이다 (ADR 0019)
     */
    @Operation(summary = "로그인 여부, 닉네임, 권한 (비로그인은 GUEST)")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<ViewResponseDto>> me(Authentication authentication,
                                                           @RequestAttribute(name = SessionAuthenticationFilter.SESSION_UNKNOWN, required = false) Boolean sessionUnknown) {
        if (authentication == null || !authentication.isAuthenticated()) {
            if (sessionUnknown != null) {
                throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE);
            }
            return ResponseEntity.ok(ApiResponse.ok(ViewResponseDto.builder().role("GUEST").build()));
        }
        return ResponseEntity.ok(ApiResponse.ok(customUserDetailsService.getMe(authentication.getName())));
    }

    /** 성공하면 쿠키를 붙이고 /me와 같은 형태로 회원 요약을 돌려준다 */
    @Operation(summary = "로그인 (성공하면 인증 쿠키 발급)")
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<ViewResponseDto>> login(@Valid @RequestBody LoginRequest request,
                                                              HttpServletRequest httpRequest, HttpServletResponse response) {
        AuthService.LoginResult result = authService.login(request.memberId(), request.memberPw(), request.rememberMe(), httpRequest.getRemoteAddr());
        authCookieManager.addLoginCookie(response, result.sessionId(), request.rememberMe());
        return ResponseEntity.ok(ApiResponse.ok(result.me()));
    }

    /** 로그인하지 않았어도 쿠키만 지우고 성공 */
    @Operation(summary = "로그아웃 (인증 쿠키 삭제)")
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@CookieValue(value = "SESSION_ID", required = false) String sessionId,
                                                    HttpServletResponse response) {
        authService.logout(sessionId);
        authCookieManager.deleteCookie(response, AuthCookieManager.SESSION_ID);
        return ResponseEntity.ok(ApiResponse.ok(null, "로그아웃되었습니다."));
    }

    /** 잃어버린 기기나 공용 PC의 로그인까지 끊는다. 비밀번호는 묻지 않는다: 남이 눌러도 다시 로그인하면 된다 (#363) */
    @Operation(summary = "모든 기기에서 로그아웃 (로그인 필요)")
    @PostMapping("/logout-all")
    public ResponseEntity<ApiResponse<Void>> logoutAll(Authentication authentication, HttpServletResponse response) {
        authService.logoutAll(authentication.getName());
        authCookieManager.deleteCookie(response, AuthCookieManager.SESSION_ID);
        return ResponseEntity.ok(ApiResponse.ok(null, "모든 기기에서 로그아웃되었습니다."));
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
