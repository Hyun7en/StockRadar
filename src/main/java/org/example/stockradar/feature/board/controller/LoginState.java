package org.example.stockradar.feature.board.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.example.stockradar.feature.auth.session.SessionAuthenticationFilter;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.security.core.Authentication;

/** 글·댓글을 쓰고 고치고 지우는 요청이 회원인지 비회원인지 (#215) */
final class LoginState {

    private LoginState() {
    }

    /**
     * 로그인한 회원의 memberId, 비로그인은 null.
     * 세션을 확인하지 못했으면(Redis 장애) 회원을 비회원으로 다루거나 로그인하라고 하지 않도록 503 (ADR 0019)
     */
    static String memberIdOrNull(Authentication authentication, HttpServletRequest request) {
        if (authentication != null && authentication.isAuthenticated()) {
            return authentication.getName();
        }
        if (request.getAttribute(SessionAuthenticationFilter.SESSION_UNKNOWN) != null) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE);
        }
        return null;
    }

    /** 비로그인인데 비회원 닉네임·비밀번호도 없다: 글을 쓰다 로그인이 풀린 회원일 수 있다 */
    static BusinessException loginOrGuestRequired() {
        return new BusinessException(ErrorCode.UNAUTHORIZED, "로그인하거나 닉네임과 비밀번호를 넣어 주세요.");
    }
}
