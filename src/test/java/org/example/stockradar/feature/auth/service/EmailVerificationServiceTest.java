package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.EmailVerificationService.MemberCodePurpose;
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
    private final TextMailService mail = mock(TextMailService.class);
    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final WithdrawnAccountService withdrawnAccounts = mock(WithdrawnAccountService.class);
    private final EmailVerificationService service = new EmailVerificationService(redis, rateLimiter, mail, memberRepository, withdrawnAccounts);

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
        given(redis.delete("EMAIL_VERIFY_CODE:" + EMAIL)).willReturn(true);

        service.verify(EMAIL, "123456");

        verify(redis).delete("EMAIL_VERIFY_CODE:" + EMAIL);
        verify(values).set("EMAIL_VERIFIED:" + EMAIL, "1", EmailVerificationService.VERIFIED_TTL);
    }

    @Test
    void 최근에_탈퇴한_이메일이면_번호를_맞힌_뒤에만_알려_주고_인증_표시를_남기지_않는다() {
        willThrow(new BusinessException(ErrorCode.REJOIN_BLOCKED)).given(withdrawnAccounts).requireAllowed(EMAIL);
        given(values.get("EMAIL_VERIFY_CODE:" + EMAIL)).willReturn("123456");
        given(redis.delete("EMAIL_VERIFY_CODE:" + EMAIL)).willReturn(true);

        service.sendCode(EMAIL, "1.1.1.1"); // 번호를 보낼 때는 다른 이메일과 똑같이 답한다
        assertThatThrownBy(() -> service.verify(EMAIL, "000000")).extracting("errorCode").isEqualTo(ErrorCode.VERIFY_CODE_MISMATCH);
        verifyNoInteractions(withdrawnAccounts);

        assertThatThrownBy(() -> service.verify(EMAIL, "123456")).extracting("errorCode").isEqualTo(ErrorCode.REJOIN_BLOCKED);
        verify(values, never()).set(eq("EMAIL_VERIFIED:" + EMAIL), anyString(), any(Duration.class));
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

    // --- 로그인한 회원의 인증번호 (#364) ---

    private static final String MEMBER_CODE = "MEMBER_CODE:CREATE_PASSWORD:" + EMAIL;

    @Test
    void 회원_인증번호는_내_이메일로만_보내고_가입_한도에_세지_않는다() {
        service.sendMemberCode(MemberCodePurpose.CREATE_PASSWORD, EMAIL);

        verify(values).set(eq(MEMBER_CODE), matches("\\d{6}"), eq(EmailVerificationService.CODE_TTL));
        verify(mail).sendMail(eq(EMAIL), contains("인증번호"), matches("(?s)비밀번호 만들기 인증번호: \\d{6}.*"));
        verify(rateLimiter, never()).tryAcquire(eq("EMAIL_CODE_ALL"), anyInt(), any());
    }

    @Test
    void 회원_인증번호는_하루에_10번까지_보내고_이메일이_없는_계정에는_보내지_않는다() {
        given(rateLimiter.tryAcquire("MEMBER_CODE_SEND:" + EMAIL, 10, Duration.ofDays(1))).willReturn(false);

        assertThatThrownBy(() -> service.sendMemberCode(MemberCodePurpose.CREATE_PASSWORD, EMAIL))
                .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        assertThatThrownBy(() -> service.sendMemberCode(MemberCodePurpose.CREATE_PASSWORD, "discord_12345"))
                .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.EMAIL_NOT_SET);
        verifyNoInteractions(mail);
    }

    @Test
    void 회원_인증번호는_한_번만_쓸_수_있고_틀리거나_끝났으면_거절한다() {
        given(values.get(MEMBER_CODE)).willReturn("123456", "123456", "123456", null);
        given(redis.delete(MEMBER_CODE)).willReturn(true, false); // 두 번째는 같은 번호를 동시에 낸 요청이다

        assertThatCode(() -> use("123456")).doesNotThrowAnyException();
        for (String wrong : new String[]{"123456", "000000", "123456"}) { // 이미 쓴 번호, 틀린 번호, 끝난 번호
            assertThatThrownBy(() -> use(wrong))
                    .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.VERIFY_CODE_MISMATCH);
        }
        verify(values, never()).set(startsWith("EMAIL_VERIFIED:"), anyString(), any(Duration.class)); // 가입 인증으로 쓸 수 없다
    }

    @Test
    void 회원_인증번호를_5번_넘게_틀리면_그_번호를_버린다() {
        given(rateLimiter.tryAcquire("MEMBER_CODE_TRY:CREATE_PASSWORD:" + EMAIL, 5, EmailVerificationService.CODE_TTL)).willReturn(false);

        assertThatThrownBy(() -> use("123456"))
                .extracting(EmailVerificationServiceTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        verify(redis).delete(MEMBER_CODE);
    }

    private void use(String code) {
        service.useMemberCode(MemberCodePurpose.CREATE_PASSWORD, EMAIL, code);
    }
}
