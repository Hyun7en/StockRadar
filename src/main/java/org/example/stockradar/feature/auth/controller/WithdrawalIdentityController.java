package org.example.stockradar.feature.auth.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.config.OpenApiConfig;
import org.example.stockradar.feature.auth.controller.MemberApiController.SocialLinkResponse;
import org.example.stockradar.feature.auth.dto.WithdrawalCodeRequest;
import org.example.stockradar.feature.auth.service.RememberLoginRequestResolver;
import org.example.stockradar.feature.auth.service.RoutingOAuth2UserService;
import org.example.stockradar.feature.auth.service.WithdrawalIdentityService;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** 비밀번호가 없는 소셜 회원이 탈퇴하기 전의 본인 확인 (#366). 확인은 10분 동안 한 번 쓸 수 있고, 탈퇴는 DELETE /api/v1/members/me */
@Tag(name = "회원")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/members/me/withdrawal")
@RequiredArgsConstructor
public class WithdrawalIdentityController {

    private final WithdrawalIdentityService identityService;
    private final AuthCookieManager authCookieManager;

    @Operation(summary = "탈퇴 본인 확인 번호를 내 이메일로 발송 (10분 유효)")
    @PostMapping("/code")
    public ResponseEntity<ApiResponse<Void>> sendCode(Authentication authentication) {
        identityService.sendCode(authentication.getName());
        return ResponseEntity.ok(ApiResponse.ok(null, "인증번호를 메일로 보냈습니다. (10분 내 입력)"));
    }

    @Operation(summary = "탈퇴 본인 확인 번호 확인")
    @PostMapping("/code/verify")
    public ResponseEntity<ApiResponse<Void>> confirmCode(@Valid @RequestBody WithdrawalCodeRequest request, Authentication authentication) {
        identityService.confirmCode(authentication.getName(), request.code());
        return ResponseEntity.ok(ApiResponse.ok(null, "본인 확인을 마쳤습니다."));
    }

    /** 화면은 받은 주소로 이동하고, 다녀오면 /profile/withdraw?social=confirmed(또는 not_linked, expired, failed)로 돌아온다 */
    @Operation(summary = "이메일이 없는 소셜 계정의 탈퇴 본인 확인 시작 (확인 쿠키와 제공자 인증 주소)")
    @PostMapping("/social/{provider}")
    public ResponseEntity<ApiResponse<SocialLinkResponse>> startSocial(@PathVariable String provider, Authentication authentication,
                                                                       HttpServletResponse response) {
        String token = identityService.startSocial(authentication.getName(), provider);
        authCookieManager.addCookie(response, RoutingOAuth2UserService.WITHDRAWAL_COOKIE, token, WithdrawalIdentityService.SOCIAL_TTL);
        return ResponseEntity.ok(ApiResponse.ok(new SocialLinkResponse(
                "/oauth2/authorization/" + provider + RememberLoginRequestResolver.WITHDRAWAL_QUERY)));
    }
}
