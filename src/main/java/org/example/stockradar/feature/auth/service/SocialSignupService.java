package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.SocialSignupResponse;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** 처음 소셜 로그인한 사람의 가입 (#320, ADR 0033). 소셜 계정 정보는 화면이 아니라 SocialSignupStore에서만 읽는다 */
@Service
@RequiredArgsConstructor
public class SocialSignupService {

    private final SocialSignupStore signupStore;
    private final SocialLoginService socialLoginService;
    private final LoginSessionService loginSessionService;

    public record SignedUp(String memberId, String sessionId, boolean remember) {
    }

    public SocialSignupResponse get(String token) {
        SocialAccount account = findPending(token).account();
        return new SocialSignupResponse(account.provider(), account.email(), socialLoginService.suggestNickname());
    }

    /** 가입시키고 바로 로그인시킨다 */
    public SignedUp signUp(String token, String nickname) {
        SocialSignupStore.Pending pending = findPending(token);
        String memberId = register(pending.account(), nickname);
        String sessionId = UUID.randomUUID().toString();
        loginSessionService.saveSession(sessionId, memberId, pending.remember());
        signupStore.delete(token);
        return new SignedUp(memberId, sessionId, pending.remember());
    }

    private String register(SocialAccount account, String nickname) {
        try {
            return socialLoginService.register(account, nickname);
        } catch (DataIntegrityViolationException e) {
            // 두 번 누르기처럼 같은 순간에 같은 계정, 이메일, 닉네임이 저장됐다. 실패한 트랜잭션은 끝났으니 새로 읽어 처음부터 판단한다
            return socialLoginService.register(account, nickname);
        }
    }

    private SocialSignupStore.Pending findPending(String token) {
        SocialSignupStore.Pending pending = signupStore.find(token);
        if (pending == null) {
            throw new BusinessException(ErrorCode.SOCIAL_SIGNUP_EXPIRED);
        }
        return pending;
    }
}
