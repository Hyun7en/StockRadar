package org.example.stockradar.feature.auth.service;

import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class PhoneVerificationServiceTest {

    private static final String PHONE = "01012345678";

    private final RedisTemplate<String, String> redis = mock(RedisTemplate.class);
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final RedisRateLimiter rateLimiter = mock(RedisRateLimiter.class);
    private final CoolsmsService sms = mock(CoolsmsService.class);
    private final PhoneVerificationService service = new PhoneVerificationService(redis, rateLimiter, sms);

    @BeforeEach
    void setUp() {
        given(redis.opsForValue()).willReturn(values);
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any())).willReturn(true);
    }

    @Test
    void 발송하면_6자리_코드를_3분_저장하고_문자로_보낸다() {
        given(sms.sendSms(anyString(), anyString())).willReturn(true);

        service.sendCode(PHONE, "1.1.1.1");

        verify(values).set(eq("PHONE_VERIFY:" + PHONE), matches("\\d{6}"), eq(PhoneVerificationService.CODE_TTL));
        verify(sms).sendSms(eq(PHONE), contains("인증번호"));
    }

    @Test
    void 문자_발송이_실패하면_코드를_지우고_502() {
        given(sms.sendSms(anyString(), anyString())).willReturn(false);

        assertThatThrownBy(() -> service.sendCode(PHONE, "1.1.1.1"))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.NOTIFICATION_SEND_FAILED);
        verify(redis).delete("PHONE_VERIFY:" + PHONE);
    }

    @Test
    void 발송_한도를_넘으면_429이고_문자를_보내지_않는다() {
        given(rateLimiter.tryAcquire(eq("SMS_PHONE:" + PHONE), anyInt(), any())).willReturn(false);

        assertThatThrownBy(() -> service.sendCode(PHONE, "1.1.1.1"))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        verifyNoInteractions(sms);
    }

    @Test
    void 맞는_코드면_그_번호에_인증_완료를_남긴다() {
        given(values.get("PHONE_VERIFY:" + PHONE)).willReturn("123456");

        service.verify(PHONE, "123456");

        verify(redis).delete("PHONE_VERIFY:" + PHONE);
        verify(values).set("PHONE_VERIFIED:" + PHONE, "1", PhoneVerificationService.VERIFIED_TTL);
    }

    @Test
    void 틀린_코드면_인증_완료를_남기지_않는다() {
        given(values.get("PHONE_VERIFY:" + PHONE)).willReturn("123456");

        assertThatThrownBy(() -> service.verify(PHONE, "000000"))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.VERIFY_CODE_MISMATCH);
        verify(values, never()).set(eq("PHONE_VERIFIED:" + PHONE), anyString(), any(Duration.class));
    }

    @Test
    void 인증_완료는_그_번호로_한_번만_쓸_수_있다() {
        given(redis.delete("PHONE_VERIFIED:" + PHONE)).willReturn(true, false);

        assertThatCode(() -> service.consumeVerified(PHONE)).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.consumeVerified(PHONE))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.PHONE_NOT_VERIFIED);
    }

    @Test
    void 다른_번호로_인증했으면_가입할_수_없다() {
        given(redis.delete("PHONE_VERIFIED:01099999999")).willReturn(false);

        assertThatThrownBy(() -> service.consumeVerified("01099999999"))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.PHONE_NOT_VERIFIED);
    }
}
