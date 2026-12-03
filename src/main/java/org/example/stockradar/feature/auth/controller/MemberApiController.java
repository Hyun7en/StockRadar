package org.example.stockradar.feature.auth.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.dto.ProfileResponse;
import org.example.stockradar.feature.auth.dto.ProfileUpdateRequest;
import org.example.stockradar.feature.auth.service.MemberService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** 회원 API (ADR 0008) */
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberApiController {

    private final MemberService memberService;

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

    private String requireLogin(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return authentication.getName();
    }
}
