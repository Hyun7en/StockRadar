package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mail.MailSendException;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class EmailVerificationServiceTest {

    private static final String EMAIL = "new@test.com";

    private final RedisTemplate<String, String> redis = mock(RedisTemplate.class);
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final RedisRateLimiter rateLimiter = mock(RedisRateLimiter.class);
    private final SmtpMailService mail = mock(SmtpMailService.class);
    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final EmailVerificationService service = new EmailVerificationService(redis, rateLimiter, mail, memberRepository);

    @BeforeEach
    void setUp() {
        given(redis.opsForValue()).willReturn(values);
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any())).willReturn(true);
    }

    private static ErrorCode code(Throwable e) {
        return ((BusinessException) e).getErrorCode();
    }

    @Test
    void 발송하면_6자리_코드를_10분_저장하고_그_주소로_메일을_보낸다() {
        service.sendCode(EMAIL, "1.1.1.1");

        verify(values).set(eq("EMAIL_VERIFY_CODE:" + EMAIL), matches("\\d{6}"), eq(EmailVerificationService.CODE_TTL));
        verify(mail).sendMail(eq(EMAIL), contains("인증번호"), matches("(?s).*\\d{6}.*"));
    }

    @Test
    void 사이트_전체의_하루_한도를_넘으면_메일을_보내지_않고_소셜_로그인을_안내한다() {
        given(rateLimiter.tryAcquire("EMAIL_CODE_ALL", 100, Duration.ofDays(1))).willReturn(false);

        assertThatThrownBy(() -> service.sendCode(EMAIL, "1.1.1.1"))
                .hasMessageContaining("구글이나 디스코드")
                .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        verifyNoInteractions(mail);
        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void 이미_가입한_이메일이면_409이고_메일을_보내지_않는다() {
        given(memberRepository.findByMemberId(EMAIL)).willReturn(new Member(EMAIL, "h", "a", "010", Role.MEMBER));

        assertThatThrownBy(() -> service.sendCode(EMAIL, "1.1.1.1"))
                .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.DUPLICATE_MEMBER);
        verifyNoInteractions(mail);
        verify(rateLimiter, never()).tryAcquire(eq("EMAIL_CODE_ALL"), anyInt(), any()); // 보내지 않은 메일은 하루 한도에 세지 않는다
    }

    @Test
    void 발송_한도를_넘으면_429이고_메일을_보내지_않는다() {
        given(rateLimiter.tryAcquire(eq("EMAIL_CODE:" + EMAIL), anyInt(), any())).willReturn(false);

        assertThatThrownBy(() -> service.sendCode(EMAIL, "1.1.1.1"))
                .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        verifyNoInteractions(mail);
        verify(rateLimiter, never()).tryAcquire(eq("EMAIL_CODE_ALL"), anyInt(), any());
    }

    @Test
    void 메일_발송이_실패하면_코드를_지우고_발송_실패로_알린다() {
        willThrow(new MailSendException("smtp down")).given(mail).sendMail(anyString(), anyString(), anyString());

        assertThatThrownBy(() -> service.sendCode(EMAIL, "1.1.1.1"))
                .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.NOTIFICATION_SEND_FAILED);
        verify(redis).delete("EMAIL_VERIFY_CODE:" + EMAIL);
    }

    @Test
    void 코드가_맞으면_코드를_지우고_인증_표시를_남긴다() {
        given(values.get("EMAIL_VERIFY_CODE:" + EMAIL)).willReturn("123456");

        service.verify(EMAIL, "123456");

        verify(redis).delete("EMAIL_VERIFY_CODE:" + EMAIL);
        verify(values).set("EMAIL_VERIFIED:" + EMAIL, "1", EmailVerificationService.VERIFIED_TTL);
    }

    @Test
    void 코드가_틀리면_인증되지_않는다() {
        given(values.get("EMAIL_VERIFY_CODE:" + EMAIL)).willReturn("123456");

        assertThatThrownBy(() -> service.verify(EMAIL, "000000"))
                .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.VERIFY_CODE_MISMATCH);
        verify(values, never()).set(eq("EMAIL_VERIFIED:" + EMAIL), anyString(), any(Duration.class));
    }

    @Test
    void 대입_시도가_5회를_넘으면_코드를_폐기한다() {
        given(rateLimiter.tryAcquire(eq("EMAIL_VERIFY:" + EMAIL), anyInt(), any())).willReturn(false);

        assertThatThrownBy(() -> service.verify(EMAIL, "123456"))
                .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        verify(redis).delete("EMAIL_VERIFY_CODE:" + EMAIL);
    }

    @Test
    void 인증_표시는_한_번만_쓸_수_있다() {
        given(redis.delete("EMAIL_VERIFIED:" + EMAIL)).willReturn(true, false);

        assertThatCode(() -> service.consumeVerified(EMAIL)).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.consumeVerified(EMAIL))
                .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED);
    }
}
