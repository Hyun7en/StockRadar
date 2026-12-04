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
    private final RedisRateLimiter rateLimiter = mock(RedisRateLimiter.class);
    private final AuthService service = new AuthService(memberRepository, encoder, jwt, sessions, rateLimiter);

    private final Member member = new Member("me@test.com", "hash", "나", "01012345678", Role.MEMBER);

    @Test
    void 비밀번호가_맞으면_세션을_저장하고_토큰을_준다() {
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        given(encoder.matches("pw", "hash")).willReturn(true);
        given(jwt.generateAccessToken("me@test.com")).willReturn("access");

        AuthService.LoginResult result = service.login("me@test.com", "pw");

        assertThat(result.role()).isEqualTo("MEMBER");
        assertThat(result.accessToken()).isEqualTo("access");
        verify(sessions).saveSession(eq(result.sessionId()), eq("me@test.com"), anyLong());
        verify(rateLimiter).reset("LOGIN_FAIL:me@test.com");
    }

    @Test
    void 비밀번호가_틀리거나_없는_아이디면_같은_LOGIN_FAILED이고_실패를_센다() {
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        given(encoder.matches("bad", "hash")).willReturn(false);

        assertThatThrownBy(() -> service.login("me@test.com", "bad"))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.LOGIN_FAILED);
        assertThatThrownBy(() -> service.login("nobody@test.com", "bad"))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.LOGIN_FAILED);
        verify(rateLimiter).tryAcquire(eq("LOGIN_FAIL:me@test.com"), anyInt(), any());
        verify(sessions, never()).saveSession(any(), any(), anyLong());
    }

    @Test
    void 실패가_쌓이면_비밀번호를_보지_않고_429() {
        given(rateLimiter.isBlocked(eq("LOGIN_FAIL:me@test.com"), anyInt())).willReturn(true);

        assertThatThrownBy(() -> service.login("me@test.com", "pw"))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        verifyNoInteractions(memberRepository);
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

        assertThatThrownBy(() -> real.login("long@test.com", base + "different"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.LOGIN_FAILED);
    }
}
