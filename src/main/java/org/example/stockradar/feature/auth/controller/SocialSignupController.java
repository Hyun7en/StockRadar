package org.example.stockradar.feature.auth.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.SocialSignupRequest;
import org.example.stockradar.feature.auth.dto.SocialSignupResponse;
import org.example.stockradar.feature.auth.dto.ViewResponseDto;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.auth.service.SocialSignupService;
import org.example.stockradar.feature.auth.service.SocialSignupStore;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 처음 소셜 로그인한 사람의 가입 화면 API (ADR 0033). 누구인지는 OAuth2LoginSuccessHandler가 준 쿠키로 안다 */
@Tag(name = "소셜 가입", description = "처음 소셜 로그인한 사람의 가입 (공개)")
@RestController
@RequestMapping("/api/v1/auth/social-signup")
@RequiredArgsConstructor
public class SocialSignupController {

    private final SocialSignupService socialSignupService;
    private final CustomUserDetailsService customUserDetailsService;
    private final AuthCookieManager authCookieManager;

    @Operation(summary = "가입할 소셜 계정과 추천 닉네임")
    @GetMapping
    public ResponseEntity<ApiResponse<SocialSignupResponse>> get(@CookieValue(value = SocialSignupStore.COOKIE, required = false) String token) {
        return ResponseEntity.ok(ApiResponse.ok(socialSignupService.get(token)));
    }

    /** 성공하면 로그인과 같은 쿠키와 응답을 준다. 닉네임이 겹치면 같은 쿠키로 다시 부를 수 있다 */
    @Operation(summary = "소셜 계정으로 가입 (성공하면 인증 쿠키 발급)")
    @PostMapping
    public ResponseEntity<ApiResponse<ViewResponseDto>> signUp(@CookieValue(value = SocialSignupStore.COOKIE, required = false) String token,
                                                               @Valid @RequestBody SocialSignupRequest request, HttpServletResponse response) {
        SocialSignupService.SignedUp result = socialSignupService.signUp(token, request.nickname());
        authCookieManager.addLoginCookie(response, result.sessionId(), result.remember());
        authCookieManager.deleteCookie(response, SocialSignupStore.COOKIE);
        return ResponseEntity.ok(ApiResponse.ok(ViewResponseDto.builder()
                .memberId(result.memberId()).role(customUserDetailsService.getMemberRole(result.memberId())).build()));
    }
}
