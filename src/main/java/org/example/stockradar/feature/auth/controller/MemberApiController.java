package org.example.stockradar.feature.auth.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.dto.ProfileResponse;
import org.example.stockradar.feature.auth.dto.ProfileUpdateRequest;
import org.example.stockradar.feature.auth.jwt.AuthCookieManager;
import org.example.stockradar.feature.auth.service.MemberService;
import org.example.stockradar.feature.auth.service.SocialLinkIntentStore;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

/** 회원 API (ADR 0008) */
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberApiController {

    private static final Set<String> SOCIAL_PROVIDERS = Set.of("naver", "google", "discord");

    private final MemberService memberService;
    private final SocialLinkIntentStore linkIntentStore;
    private final AuthCookieManager authCookieManager;

    /** 회원가입. 먼저 /api/v1/auth/sms-codes/verify로 같은 번호를 인증해야 한다 */
    @PostMapping
    public ResponseEntity<ApiResponse<Void>> signup(@Valid @RequestBody MemberSignupDto request) {
        memberService.signUp(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(null, "회원가입이 완료되었습니다."));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<ProfileResponse>> me(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(memberService.getProfile(requireLogin(authentication))));
    }

    @PatchMapping("/me")
    public ResponseEntity<ApiResponse<ProfileResponse>> updateMe(@Valid @RequestBody ProfileUpdateRequest request,
                                                                 Authentication authentication) {
        ProfileResponse profile = memberService.updateProfile(requireLogin(authentication), request);
        return ResponseEntity.ok(ApiResponse.ok(profile, "회원정보가 수정되었습니다."));
    }

    /**
     * 소셜 계정 연결 시작 (#80). 연결 요청 쿠키를 주고 제공자 인증 주소를 돌려준다.
     * 화면은 그 주소로 이동하고, 인증이 끝나면 /profile?linked={provider}로 돌아온다
     */
    @PostMapping("/me/social-links/{provider}")
    public ResponseEntity<ApiResponse<SocialLinkResponse>> startSocialLink(@PathVariable String provider,
                                                                          Authentication authentication,
                                                                          HttpServletResponse response) {
        String memberId = requireLogin(authentication);
        if (!SOCIAL_PROVIDERS.contains(provider)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "지원하지 않는 소셜 계정입니다.");
        }
        authCookieManager.addCookie(response, SocialLinkIntentStore.COOKIE, linkIntentStore.create(memberId), SocialLinkIntentStore.TTL);
        return ResponseEntity.ok(ApiResponse.ok(new SocialLinkResponse("/oauth2/authorization/" + provider)));
    }

    public record SocialLinkResponse(String authorizationUrl) {
    }

    private String requireLogin(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return authentication.getName();
    }
}
