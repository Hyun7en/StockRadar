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

    /*
     * 로그인 실패 제한 (#83). 계정만 세면 누구나 남의 계정을 잠글 수 있어서 세 가지로 나눠 센다.
     * - 계정+IP: 한 곳에서 한 계정의 비밀번호를 맞히는 것을 막는다. 다른 IP의 본인 로그인은 막지 않는다
     * - IP: 한 IP가 여러 계정에 흔한 비밀번호를 대입하는 것을 막는다
     * - 계정: 여러 IP에 나눠 한 계정을 맞히는 것을 늦춘다. IP 하나가 보탤 수 있는 실패가 제한돼 있어 잠그려면 IP가 여럿 필요하다
     * 계정 키(LOGIN_FAIL:{memberId})는 비밀번호 재설정 때 지운다 (AccountRecoveryService)
     */
    private static final int PAIR_MAX_FAILURES = 5;
    private static final Duration PAIR_WINDOW = Duration.ofMinutes(15);
    private static final int IP_MAX_FAILURES = 20;
    private static final Duration IP_WINDOW = Duration.ofMinutes(15);
    private static final int ACCOUNT_MAX_FAILURES = 50;
    private static final Duration ACCOUNT_WINDOW = Duration.ofHours(1);

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenRedisService refreshTokenRedisService;
    private final RedisRateLimiter rateLimiter;

    public record LoginResult(String memberId, String role, String accessToken, String sessionId) {
    }

    public LoginResult login(String memberId, String password, boolean remember, String clientIp) {
        // DB는 대소문자·악센트를 무시하고 찾으므로, 입력값이 아니라 찾은 회원의 아이디로 센다 (#174)
        Member member = memberRepository.findByMemberId(memberId);
        String accountKey = "LOGIN_FAIL:" + (member == null ? memberId : member.getMemberId());
        String pairKey = accountKey + ":" + clientIp;
        String ipKey = "LOGIN_FAIL_IP:" + clientIp;
        if (rateLimiter.isBlocked(pairKey, PAIR_MAX_FAILURES)
                || rateLimiter.isBlocked(ipKey, IP_MAX_FAILURES)
                || rateLimiter.isBlocked(accountKey, ACCOUNT_MAX_FAILURES)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "로그인 시도가 너무 많습니다. 잠시 후 다시 시도해주세요.");
        }

        // 아이디 존재 여부가 드러나지 않도록 같은 오류
        if (member == null || !passwordEncoder.matches(password, member.getMemberPw())) {
            rateLimiter.tryAcquire(pairKey, PAIR_MAX_FAILURES, PAIR_WINDOW);
            rateLimiter.tryAcquire(ipKey, IP_MAX_FAILURES, IP_WINDOW);
            rateLimiter.tryAcquire(accountKey, ACCOUNT_MAX_FAILURES, ACCOUNT_WINDOW);
            throw new BusinessException(ErrorCode.LOGIN_FAILED);
        }
        rateLimiter.reset(pairKey);

        String sessionId = UUID.randomUUID().toString();
        // SESSION_ID → memberId 를 Redis에 저장 (토큰 갱신용)
        refreshTokenRedisService.saveSession(sessionId, member.getMemberId(), remember);
        return new LoginResult(member.getMemberId(), member.getRole().name(),
                jwtTokenProvider.generateAccessToken(member.getMemberId()), sessionId);
    }

    public void logout(String sessionId) {
        if (sessionId != null) {
            refreshTokenRedisService.deleteRefreshToken(sessionId);
        }
    }
}
