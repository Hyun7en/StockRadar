package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mail.MailSendException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
@ExtendWith(OutputCaptureExtension.class)
class AccountRecoveryServiceTest {

    private final MemberRepository members = mock(MemberRepository.class);
    private final PhoneVerificationService phone = mock(PhoneVerificationService.class);
    private final SmtpMailService mail = mock(SmtpMailService.class);
    private final RedisTemplate<String, String> redis = mock(RedisTemplate.class);
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final RedisRateLimiter limiter = mock(RedisRateLimiter.class);
    private final LoginSessionService sessions = mock(LoginSessionService.class);
    private final AccountRecoveryService service =
            new AccountRecoveryService(members, phone, mail, redis, encoder, limiter, sessions);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "frontendUrl", "http://front.test");
        given(redis.opsForValue()).willReturn(values);
        given(limiter.tryAcquire(anyString(), anyInt(), any())).willReturn(true);
    }

    private Member member(String id) {
        return new Member(id, "old-hash", "회원", "01011112222", Role.MEMBER);
    }

    @Test
    void 인증한_번호의_아이디를_가려서_준다() {
        given(members.findAllByMemberPhone("01011112222")).willReturn(List.of(member("abcdef@test.com"), member("x@test.com")));

        assertThat(service.findMaskedIds("01011112222")).containsExactly("ab****@test.com", "x****@test.com");
        verify(phone).consumeVerified("01011112222");
    }

    @Test
    void 인증하지_않은_번호는_조회하지_않는다() {
        willThrow(new BusinessException(ErrorCode.PHONE_NOT_VERIFIED)).given(phone).consumeVerified("01011112222");

        assertThatThrownBy(() -> service.findMaskedIds("01011112222"))
                .extracting("errorCode").isEqualTo(ErrorCode.PHONE_NOT_VERIFIED);
        verifyNoInteractions(members);
    }

    @Test
    void 가입한_이메일이면_토큰을_저장하고_프론트_링크를_메일로() {
        given(members.findByMemberId("me@test.com")).willReturn(member("me@test.com"));

        service.sendResetMail("me@test.com", "1.2.3.4");

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(values).set(key.capture(), eq("me@test.com"), eq(Duration.ofMinutes(10)));
        String token = key.getValue().substring("PW_RESET:".length());
        verify(mail).sendMail(eq("me@test.com"), any(), contains("http://front.test/password-reset?token=" + token));
    }

    @Test
    void 비슷한_글자로_입력해도_가입한_주소로만_보낸다() {
        // DB는 대소문자·악센트를 무시하고 회원을 찾는다. 입력한 주소로 보내면 남이 링크를 받는다 (#174)
        given(members.findByMemberId("mé@test.com")).willReturn(member("me@test.com"));

        service.sendResetMail("mé@test.com", "1.2.3.4");

        verify(mail).sendMail(eq("me@test.com"), any(), any());
        verify(values).set(startsWith("PW_RESET:"), eq("me@test.com"), any(Duration.class));
        verify(limiter).tryAcquire(eq("PW_RESET_MAIL:me@test.com"), anyInt(), any());
        verifyNoMoreInteractions(mail);
    }

    @Test
    void 메일을_보내지_못해도_없는_이메일과_같이_끝나고_토큰을_지운다(CapturedOutput output) {
        // 회원만 500이면 가입 여부가 드러난다. SMTP 오류 메시지에는 받는 주소가 들어갈 수 있다 (#209)
        given(members.findByMemberId("me@test.com")).willReturn(member("me@test.com"));
        willThrow(new MailSendException("550 5.1.1 <me@test.com> rejected")).given(mail).sendMail(any(), any(), any());

        assertThatCode(() -> service.sendResetMail("me@test.com", "1.2.3.4")).doesNotThrowAnyException();

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(values).set(key.capture(), eq("me@test.com"), any(Duration.class));
        verify(redis).delete(key.getValue());
        assertThat(output).contains("비밀번호 재설정 메일 발송 실패").doesNotContain("me@test.com");
    }

    @Test
    void 없는_이메일은_조용히_끝낸다() {
        service.sendResetMail("nobody@test.com", "1.2.3.4");

        verifyNoInteractions(mail);
        verify(values, never()).set(any(), any(), any(Duration.class));
    }

    @Test
    void 요청이_많으면_429() {
        given(limiter.tryAcquire(startsWith("PW_RESET_MAIL:"), anyInt(), any())).willReturn(false);

        assertThatThrownBy(() -> service.sendResetMail("me@test.com", "1.2.3.4"))
                .extracting("errorCode").isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        verifyNoInteractions(mail);
    }

    @Test
    void 토큰이_맞으면_비밀번호를_바꾸고_로그인_잠금을_풀고_모든_세션을_끊는다() {
        Member me = member("me@test.com");
        given(values.getAndDelete("PW_RESET:tok")).willReturn("me@test.com");
        given(members.findByMemberId("me@test.com")).willReturn(me);
        given(encoder.encode("newpw")).willReturn("new-hash");

        service.resetPassword("tok", "newpw");

        assertThat(me.getMemberPw()).isEqualTo("new-hash");
        verify(limiter).reset("LOGIN_FAIL:me@test.com");
        verify(sessions).deleteAllSessions("me@test.com"); // 다른 기기 로그인도 끊는다 (#111)
    }

    @Test
    void 없거나_쓴_토큰은_ERR_030() {
        given(values.getAndDelete("PW_RESET:used")).willReturn(null);

        assertThatThrownBy(() -> service.resetPassword("used", "newpw"))
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_RESET_TOKEN);
        verifyNoInteractions(encoder, sessions);
    }
}
