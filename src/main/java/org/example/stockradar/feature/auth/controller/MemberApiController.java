package org.example.stockradar.feature.auth.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.example.stockradar.config.OpenApiConfig;
import org.springframework.web.bind.annotation.ResponseStatus;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.MemberCountsDto;
import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.dto.PasswordChangeRequest;
import org.example.stockradar.feature.auth.dto.PasswordCreateRequest;
import org.example.stockradar.feature.auth.dto.ProfileResponse;
import org.example.stockradar.feature.auth.dto.ProfileUpdateRequest;
import org.example.stockradar.feature.auth.dto.WithdrawRequest;
import org.example.stockradar.feature.auth.dto.WriteConfirmRequest;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.feature.auth.service.MemberService;
import org.example.stockradar.feature.auth.service.MemberWithdrawalService;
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
@Tag(name = "회원", description = "회원가입, 내 정보, 소셜 계정 연결")
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberApiController {

    private static final Set<String> SOCIAL_PROVIDERS = Set.of("google", "discord");

    private final MemberService memberService;
    private final MemberWithdrawalService memberWithdrawalService;
    private final SocialLinkIntentStore linkIntentStore;
    private final AuthCookieManager authCookieManager;

    /** 회원가입. 먼저 /api/v1/auth/email-codes/verify와 /api/v1/auth/sms-codes/verify로 같은 이메일·번호를 인증해야 한다 */
    @Operation(summary = "회원가입 (메일·SMS 인증을 먼저 마쳐야 함)")
    @ResponseStatus(HttpStatus.CREATED) // 문서에 201로 보이게 (실제 상태는 ResponseEntity가 정함)
    @PostMapping
    public ResponseEntity<ApiResponse<Void>> signup(@Valid @RequestBody MemberSignupDto request) {
        memberService.signUp(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(null, "회원가입이 완료되었습니다."));
    }

    @Operation(summary = "내 정보 조회")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<ProfileResponse>> me(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(memberService.getProfile(requireLogin(authentication))));
    }

    @Operation(summary = "내 제품, 글, 댓글 수 (헤더 메뉴)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @GetMapping("/me/counts")
    public ResponseEntity<ApiResponse<MemberCountsDto>> myCounts(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(memberService.getCounts(requireLogin(authentication))));
    }

    @Operation(summary = "내 정보 수정 (휴대폰 번호를 바꾸면 SMS 인증 필요)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @PatchMapping("/me")
    public ResponseEntity<ApiResponse<ProfileResponse>> updateMe(@Valid @RequestBody ProfileUpdateRequest request,
                                                                 Authentication authentication) {
        ProfileResponse profile = memberService.updateProfile(requireLogin(authentication), request);
        return ResponseEntity.ok(ApiResponse.ok(profile, "회원정보가 수정되었습니다."));
    }

    @Operation(summary = "비밀번호 변경 (현재 비밀번호 확인, 다른 기기는 로그아웃)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @PutMapping("/me/password")
    public ResponseEntity<ApiResponse<Void>> changePassword(@Valid @RequestBody PasswordChangeRequest request,
                                                            @CookieValue(value = AuthCookieManager.SESSION_ID, required = false) String sessionId,
                                                            Authentication authentication) {
        memberService.changePassword(requireLogin(authentication), request.currentPassword(), request.newPassword(), sessionId);
        return ResponseEntity.ok(ApiResponse.ok(null, "비밀번호를 바꿨습니다."));
    }

    @Operation(summary = "비밀번호를 만들 인증번호를 내 이메일로 발송 (비밀번호가 없는 소셜 회원, 10분 유효)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @PostMapping("/me/password-codes")
    public ResponseEntity<ApiResponse<Void>> sendPasswordCode(Authentication authentication) {
        memberService.sendPasswordCode(requireLogin(authentication));
        return ResponseEntity.ok(ApiResponse.ok(null, "인증번호를 메일로 보냈습니다. (10분 내 입력)"));
    }

    @Operation(summary = "비밀번호 만들기 (비밀번호가 없는 소셜 회원, 메일 인증번호 확인, 다른 기기는 로그아웃)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @PostMapping("/me/password")
    public ResponseEntity<ApiResponse<Void>> createPassword(@Valid @RequestBody PasswordCreateRequest request,
                                                            @CookieValue(value = AuthCookieManager.SESSION_ID, required = false) String sessionId,
                                                            Authentication authentication) {
        memberService.createPassword(requireLogin(authentication), request.code(), request.newPassword(), sessionId);
        return ResponseEntity.ok(ApiResponse.ok(null, "비밀번호를 만들었습니다."));
    }

    @Operation(summary = "내 글과 댓글을 고칠 때도 비밀번호 확인 켜고 끄기 (끌 때는 비밀번호 확인)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @PutMapping("/me/write-confirm")
    public ResponseEntity<ApiResponse<ProfileResponse>> setWriteConfirm(@Valid @RequestBody WriteConfirmRequest request,
                                                                        Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(
                memberService.setConfirmWrites(requireLogin(authentication), request.enabled(), request.password())));
    }

    /**
     * 소셜 계정 연결 시작 (#80). 연결 요청 쿠키를 주고 제공자 인증 주소를 돌려준다.
     * 화면은 그 주소로 이동하고, 인증이 끝나면 /profile?linked={provider}로 돌아온다
     */
    @Operation(summary = "소셜 계정 연결 시작 (연결 쿠키와 제공자 인증 주소)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @PostMapping("/me/social-links/{provider}")
    public ResponseEntity<ApiResponse<SocialLinkResponse>> startSocialLink(@PathVariable String provider,
                                                                          Authentication authentication,
                                                                          HttpServletResponse response) {
        String memberId = requireLogin(authentication);
        requireProvider(provider);
        authCookieManager.addCookie(response, SocialLinkIntentStore.COOKIE, linkIntentStore.create(memberId), SocialLinkIntentStore.TTL);
        return ResponseEntity.ok(ApiResponse.ok(new SocialLinkResponse("/oauth2/authorization/" + provider)));
    }

    @Operation(summary = "소셜 계정 연결 해제 (비밀번호가 없으면 마지막 하나는 해제할 수 없음)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @DeleteMapping("/me/social-links/{provider}")
    public ResponseEntity<ApiResponse<ProfileResponse>> unlinkSocial(@PathVariable String provider, Authentication authentication) {
        String memberId = requireLogin(authentication);
        requireProvider(provider);
        return ResponseEntity.ok(ApiResponse.ok(memberService.unlinkSocial(memberId, provider), "소셜 계정 연결을 해제했습니다."));
    }

    public record SocialLinkResponse(String authorizationUrl) {
    }

    /** 되돌릴 수 없다. 지우는 것과 남기는 것은 ADR 0017 */
    @Operation(summary = "회원 탈퇴 (비밀번호 확인, 모든 기기 로그아웃)")
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @DeleteMapping("/me")
    public ResponseEntity<ApiResponse<Void>> withdraw(@RequestBody WithdrawRequest request, Authentication authentication,
                                                      HttpServletResponse response) {
        memberWithdrawalService.withdraw(requireLogin(authentication), request.password(), Boolean.TRUE.equals(request.leaveDiscordServer()));
        authCookieManager.deleteCookie(response, AuthCookieManager.SESSION_ID);
        return ResponseEntity.ok(ApiResponse.ok(null, "탈퇴했습니다."));
    }

    private static void requireProvider(String provider) {
        if (!SOCIAL_PROVIDERS.contains(provider)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "지원하지 않는 소셜 계정입니다.");
        }
    }

    private String requireLogin(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return authentication.getName();
    }
}
