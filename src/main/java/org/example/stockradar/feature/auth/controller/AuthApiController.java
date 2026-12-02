package org.example.stockradar.feature.auth.controller;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.ViewResponseDto;
import org.example.stockradar.feature.auth.jwt.AuthCookieManager;
import org.example.stockradar.feature.auth.jwt.JwtTokenProvider;
import org.example.stockradar.feature.auth.jwt.RefreshTokenRedisService;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

/** 인증 JSON API. 로그인·회원가입·로그아웃은 아직 폼(AuthController)이고 Step 7에서 옮긴다 (ADR 0008) */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthApiController {

    private final CustomUserDetailsService customUserDetailsService;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenRedisService refreshTokenRedisService;
    private final AuthCookieManager authCookieManager;

    /** 로그인 여부와 권한. 비로그인은 401이 아니라 role=GUEST로 돌려준다 (화면이 메뉴를 바꾸는 데 쓴다) */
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

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<Void>> refresh(@CookieValue(value = "SESSION_ID", required = false) String sessionId,
                                                     HttpServletResponse response) {
        if (sessionId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "세션이 없습니다.");
        }

        String memberId = refreshTokenRedisService.getMemberId(sessionId);
        if (memberId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "세션이 만료되었습니다.");
        }

        // 새 AccessToken은 HttpOnly 쿠키로만 전달 (응답 본문에 토큰 노출 X)
        String newAccessToken = jwtTokenProvider.generateAccessToken(memberId);
        authCookieManager.addCookie(response, AuthCookieManager.ACCESS_TOKEN, newAccessToken,
                Duration.ofMillis(jwtTokenProvider.getAccessTokenValidity()));

        return ResponseEntity.ok(ApiResponse.ok(null, "refreshed"));
    }
}
