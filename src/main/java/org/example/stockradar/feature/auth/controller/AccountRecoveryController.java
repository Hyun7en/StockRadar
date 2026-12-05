package org.example.stockradar.feature.auth.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.FindIdRequest;
import org.example.stockradar.feature.auth.dto.PasswordResetMailRequest;
import org.example.stockradar.feature.auth.dto.PasswordResetRequest;
import org.example.stockradar.feature.auth.service.AccountRecoveryService;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 아이디 찾기·비밀번호 재설정 API (ADR 0008). 비로그인용이라 /api/v1/auth 아래 (공개) */
@Tag(name = "인증")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AccountRecoveryController {

    private final AccountRecoveryService accountRecoveryService;

    /** 먼저 /api/v1/auth/sms-codes/verify로 같은 번호를 인증해야 한다. 가린 아이디 목록(없으면 빈 목록) */
    @Operation(summary = "아이디 찾기 (SMS 인증 후, 가린 아이디 목록)")
    @PostMapping("/find-id")
    public ResponseEntity<ApiResponse<List<String>>> findId(@Valid @RequestBody FindIdRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(accountRecoveryService.findMaskedIds(request.phone())));
    }

    @Operation(summary = "비밀번호 재설정 메일 발송")
    @PostMapping("/password-reset-mails")
    public ResponseEntity<ApiResponse<Void>> sendResetMail(@Valid @RequestBody PasswordResetMailRequest request,
                                                           HttpServletRequest httpRequest) {
        accountRecoveryService.sendResetMail(request.email(), httpRequest.getRemoteAddr());
        return ResponseEntity.ok(ApiResponse.ok(null,
                "입력하신 이메일이 가입되어 있다면 비밀번호 재설정 링크를 보냈습니다. 10분 안에 진행해주세요."));
    }

    @Operation(summary = "비밀번호 재설정 (메일 링크의 토큰)")
    @PostMapping("/password-reset")
    public ResponseEntity<ApiResponse<Void>> resetPassword(@Valid @RequestBody PasswordResetRequest request) {
        accountRecoveryService.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.ok(ApiResponse.ok(null, "비밀번호를 바꿨습니다. 새 비밀번호로 로그인해주세요."));
    }
}
