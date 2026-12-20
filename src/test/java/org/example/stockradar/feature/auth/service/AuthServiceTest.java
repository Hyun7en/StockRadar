package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.jwt.JwtTokenProvider;
import org.example.stockradar.feature.auth.jwt.RefreshTokenRedisService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final JwtTokenProvider jwt = mock(JwtTokenProvider.class);
    private final RefreshTokenRedisService sessions = mock(RefreshTokenRedisService.class);
    private final FakeRateLimiter rateLimiter = new FakeRateLimiter();
    private final AuthService service = new AuthService(memberRepository, encoder, jwt, sessions, rateLimiter);

    private final Member member = new Member("me@test.com", "hash", "나", "01012345678", Role.MEMBER);

    private static final String IP = "203.0.113.10";
    private static final String ATTACKER = "198.51.100.66";

    private static ErrorCode errorOf(Runnable login) {
        try {
            login.run();
            return null;
        } catch (BusinessException e) {
            return e.getErrorCode();
        }
    }

    /** 메모리에서 세는 RedisRateLimiter (만료는 보지 않는다) */
    static class FakeRateLimiter extends RedisRateLimiter {
        private final java.util.Map<String, Integer> counts = new java.util.HashMap<>();

        FakeRateLimiter() {
            super(null);
        }

        @Override
        public boolean tryAcquire(String key, int limit, java.time.Duration window) {
            return counts.merge(key, 1, Integer::sum) <= limit;
        }

        @Override
        public boolean isBlocked(String key, int limit) {
            return count(key) >= limit;
        }

        @Override
        public void reset(String key) {
            counts.remove(key);
        }

        int count(String key) {
            return counts.getOrDefault(key, 0);
        }
    }

    @Test
    void 비밀번호가_맞으면_세션을_저장하고_토큰을_준다() {
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        given(encoder.matches("pw", "hash")).willReturn(true);
        given(jwt.generateAccessToken("me@test.com")).willReturn("access");

        AuthService.LoginResult result = service.login("me@test.com", "pw", false, IP);

        assertThat(result.role()).isEqualTo("MEMBER");
        assertThat(result.accessToken()).isEqualTo("access");
        verify(sessions).saveSession(result.sessionId(), "me@test.com", false);
    }

    @Test
    void 비밀번호가_틀리거나_없는_아이디면_같은_LOGIN_FAILED이고_실패를_센다() {
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        given(encoder.matches("bad", "hash")).willReturn(false);

        assertThat(errorOf(() -> service.login("me@test.com", "bad", false, IP))).isEqualTo(ErrorCode.LOGIN_FAILED);
        assertThat(errorOf(() -> service.login("nobody@test.com", "bad", false, IP))).isEqualTo(ErrorCode.LOGIN_FAILED);
        assertThat(rateLimiter.count("LOGIN_FAIL:me@test.com")).isEqualTo(1);
        verify(sessions, never()).saveSession(any(), any(), anyBoolean());
    }

    @Test
    void 로그인_상태_유지를_고르면_유지_세션으로_저장한다() {
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        given(encoder.matches("pw", "hash")).willReturn(true);

        AuthService.LoginResult result = service.login("me@test.com", "pw", true, IP);

        verify(sessions).saveSession(result.sessionId(), "me@test.com", true);
    }

    // --- 로그인 실패 제한 (#83) ---

    @Test
    void 다른_IP에서_실패가_쌓여도_내_IP에서는_로그인된다() {
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        given(encoder.matches("bad", "hash")).willReturn(false);
        given(encoder.matches("pw", "hash")).willReturn(true);

        for (int i = 0; i < 10; i++) {
            try { service.login("me@test.com", "bad", false, ATTACKER); } catch (BusinessException ignored) { }
        }

        assertThat(service.login("me@test.com", "pw", false, IP).memberId()).isEqualTo("me@test.com");
    }

    @Test
    void 같은_IP에서_한_계정에_5번_틀리면_그_IP는_비밀번호를_보지_않고_429() {
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        given(encoder.matches("bad", "hash")).willReturn(false);

        for (int i = 0; i < 5; i++) {
            assertThat(errorOf(() -> service.login("me@test.com", "bad", false, ATTACKER))).isEqualTo(ErrorCode.LOGIN_FAILED);
        }
        clearInvocations(encoder);

        assertThat(errorOf(() -> service.login("me@test.com", "pw", false, ATTACKER))).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        verifyNoInteractions(encoder);
    }

    @Test
    void 한_IP가_여러_계정에_20번_틀리면_그_IP는_다른_계정도_429() {
        given(encoder.matches(any(), any())).willReturn(false);
        for (int i = 0; i < 20; i++) {
            String id = "user" + i + "@test.com";
            assertThat(errorOf(() -> service.login(id, "bad", false, ATTACKER))).isEqualTo(ErrorCode.LOGIN_FAILED);
        }

        assertThat(errorOf(() -> service.login("me@test.com", "pw", false, ATTACKER))).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 여러_IP에서_한_계정에_50번_틀리면_그_계정은_잠시_429() {
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        given(encoder.matches("bad", "hash")).willReturn(false);
        for (int i = 0; i < 50; i++) {
            String ip = "10.0." + (i / 4) + "." + i;
            assertThat(errorOf(() -> service.login("me@test.com", "bad", false, ip))).isEqualTo(ErrorCode.LOGIN_FAILED);
        }

        assertThat(errorOf(() -> service.login("me@test.com", "pw", false, IP))).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 대소문자를_바꿔_입력해도_같은_계정으로_실패를_센다() {
        // DB는 대소문자·악센트를 무시하고 회원을 찾는다 (utf8mb4_unicode_ci, #174)
        given(memberRepository.findByMemberId(any())).willReturn(member);
        given(encoder.matches("bad", "hash")).willReturn(false);

        for (String id : new String[]{"me@test.com", "ME@test.com", "Me@test.com", "mE@test.com", "mé@test.com"}) {
            assertThat(errorOf(() -> service.login(id, "bad", false, ATTACKER))).isEqualTo(ErrorCode.LOGIN_FAILED);
        }

        assertThat(errorOf(() -> service.login("me@TEST.com", "pw", false, ATTACKER))).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 로그인에_성공하면_그_IP의_이_계정_실패_기록을_지운다() {
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        given(encoder.matches("bad", "hash")).willReturn(false);
        given(encoder.matches("pw", "hash")).willReturn(true);
        for (int i = 0; i < 4; i++) {
            try { service.login("me@test.com", "bad", false, IP); } catch (BusinessException ignored) { }
        }

        service.login("me@test.com", "pw", false, IP);

        assertThat(rateLimiter.count("LOGIN_FAIL:me@test.com:" + IP)).isZero();
    }

    @Test
    void 비밀번호가_72바이트를_넘으면_앞_72바이트가_같아도_로그인되지_않는다() {
        // CVE-2025-22228: BCrypt가 72바이트 뒤를 무시해 다른 비밀번호로 로그인되던 문제 (#81)
        // 6.4.4+ 업그레이드만으로는 matches가 막히지 않아 앱의 인코더로 확인한다
        org.example.stockradar.global.security.StrictBCryptPasswordEncoder bcrypt =
                new org.example.stockradar.global.security.StrictBCryptPasswordEncoder();
        String base = "a".repeat(72);
        Member stored = new Member("long@test.com", bcrypt.encode(base), "나", null, Role.MEMBER);
        given(memberRepository.findByMemberId("long@test.com")).willReturn(stored);
        AuthService real = new AuthService(memberRepository, bcrypt, jwt, sessions, rateLimiter);

        assertThatThrownBy(() -> real.login("long@test.com", base + "different", false, IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.LOGIN_FAILED);
    }
}
