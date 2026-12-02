package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.jwt.JwtTokenProvider;
import org.example.stockradar.feature.auth.jwt.RefreshTokenRedisService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

/** 아이디·비밀번호 로그인과 로그아웃. 쿠키는 컨트롤러가 붙인다 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int LOGIN_MAX_FAILURES = 10;

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenRedisService refreshTokenRedisService;
    private final RedisRateLimiter rateLimiter;

    public record LoginResult(String memberId, String role, String accessToken, String sessionId) {
    }

    public LoginResult login(String memberId, String password) {
        String failKey = "LOGIN_FAIL:" + memberId;
        if (rateLimiter.isBlocked(failKey, LOGIN_MAX_FAILURES)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "로그인 시도가 너무 많습니다. 15분 후 다시 시도해주세요.");
        }

        Member member = memberRepository.findByMemberId(memberId);
        // 아이디 존재 여부가 드러나지 않도록 같은 오류
        if (member == null || !passwordEncoder.matches(password, member.getMemberPw())) {
            rateLimiter.tryAcquire(failKey, LOGIN_MAX_FAILURES, Duration.ofMinutes(15));
            throw new BusinessException(ErrorCode.LOGIN_FAILED);
        }
        rateLimiter.reset(failKey);

        String sessionId = UUID.randomUUID().toString();
        // SESSION_ID → memberId 를 Redis에 저장 (토큰 갱신용)
        refreshTokenRedisService.saveSession(sessionId, member.getMemberId(), jwtTokenProvider.getRefreshTokenValidity());
        return new LoginResult(member.getMemberId(), member.getRole().name(),
                jwtTokenProvider.generateAccessToken(member.getMemberId()), sessionId);
    }

    public void logout(String sessionId) {
        if (sessionId != null) {
            refreshTokenRedisService.deleteRefreshToken(sessionId);
        }
    }
}
