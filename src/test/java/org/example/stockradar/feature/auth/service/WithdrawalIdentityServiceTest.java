package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.EmailVerificationService.MemberCodePurpose;
import org.example.stockradar.feature.auth.service.WithdrawalIdentityService.SocialCheck;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** 비밀번호가 없는 회원의 탈퇴 본인 확인 (#366). 인증번호와 확인한 표시가 한 번만 쓰이는지 실제 Redis에서 본다 */
@Testcontainers
class WithdrawalIdentityServiceTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static LettuceConnectionFactory factory;
    static StringRedisTemplate template;

    private final MemberRepository members = mock(MemberRepository.class);
    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final SmtpMailService mail = mock(SmtpMailService.class);
    private EmailVerificationService codes;
    private WithdrawalIdentityService service;
    private String me;

    @BeforeAll
    static void connect() {
        factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration(redis.getHost(), redis.getMappedPort(6379)));
        factory.afterPropertiesSet();
        template = new StringRedisTemplate(factory);
        template.afterPropertiesSet();
    }

    @AfterAll
    static void disconnect() {
        factory.destroy();
    }

    @BeforeEach
    void setUp() {
        codes = new EmailVerificationService(template, new RedisRateLimiter(template), mail, members, mock(WithdrawnAccountService.class));
        service = new WithdrawalIdentityService(memberRepository, codes, template);
        me = member(UUID.randomUUID() + "@test.com", "");
    }

    /** 구글 계정이 연결된 회원 */
    private String member(String memberId, String password) {
        Member member = new Member(memberId, password, "나", null, Role.MEMBER);
        member.linkSocial("google", "g-" + memberId);
        given(memberRepository.findByMemberId(memberId)).willReturn(member);
        return memberId;
    }

    private String withoutEmail() {
        return member("google_" + UUID.randomUUID(), "");
    }

    private static SocialProfile google(String providerId) {
        return new SocialProfile("google", providerId, null, false);
    }

    /** 마지막으로 보낸 메일의 번호 */
    private String mailed(String memberId) {
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(mail, atLeastOnce()).sendMail(eq(memberId), anyString(), text.capture());
        Matcher code = Pattern.compile("\\d{6}").matcher(text.getValue());
        assertThat(code.find()).isTrue();
        return code.group();
    }

    private static String other(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    private void assertNotConfirmed(String memberId) {
        assertThatThrownBy(() -> service.consume(memberId)).extracting("errorCode").isEqualTo(ErrorCode.IDENTITY_NOT_CONFIRMED);
    }

    @Test
    void 이메일로_받은_번호가_맞으면_한_번만_탈퇴할_수_있다() {
        assertNotConfirmed(me);
        service.sendCode(me);
        String code = mailed(me);
        assertNotConfirmed(me); // 번호를 받기만 했다

        assertThatThrownBy(() -> service.confirmCode(me, other(code))).extracting("errorCode").isEqualTo(ErrorCode.VERIFY_CODE_MISMATCH);
        assertNotConfirmed(me);

        service.confirmCode(me, code);
        assertThat(Duration.ofSeconds(template.getExpire("WITHDRAW_CONFIRMED:" + me))).isBetween(Duration.ofMinutes(9), Duration.ofMinutes(10));
        assertThatThrownBy(() -> service.confirmCode(me, code)).extracting("errorCode").isEqualTo(ErrorCode.VERIFY_CODE_MISMATCH); // 번호도 한 번만
        assertThatCode(() -> service.consume(me)).doesNotThrowAnyException();
        assertNotConfirmed(me);
    }

    @Test
    void 비밀번호를_만들_번호로는_확인할_수_없고_남의_확인은_쓸_수_없다() {
        codes.sendMemberCode(MemberCodePurpose.CREATE_PASSWORD, me);
        String forPassword = mailed(me);
        assertThatThrownBy(() -> service.confirmCode(me, forPassword)).extracting("errorCode").isEqualTo(ErrorCode.VERIFY_CODE_MISMATCH);

        String someone = member(UUID.randomUUID() + "@test.com", "");
        service.sendCode(someone);
        service.confirmCode(someone, mailed(someone));
        assertNotConfirmed(me);
    }

    @Test
    void 다섯_번_넘게_틀리면_맞는_번호도_쓸_수_없다() {
        service.sendCode(me);
        String code = mailed(me);
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> service.confirmCode(me, other(code))).extracting("errorCode").isEqualTo(ErrorCode.VERIFY_CODE_MISMATCH);
        }
        assertThatThrownBy(() -> service.confirmCode(me, code)).extracting("errorCode").isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        assertNotConfirmed(me);
    }

    @Test
    void 비밀번호가_있는_회원은_번호로_확인하지_않는다() {
        String hasPassword = member(UUID.randomUUID() + "@test.com", "hashed");
        assertThatThrownBy(() -> service.sendCode(hasPassword)).extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> service.confirmCode(hasPassword, "123456")).extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> service.startSocial(hasPassword, "google")).extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    void 이메일이_없는_계정은_연결된_소셜_계정으로_다녀와야_확인된다() {
        String member = withoutEmail();
        String token = service.startSocial(member, "google");
        assertNotConfirmed(member); // 시작하기만 했다

        assertThat(service.confirmSocial(token, google("g-" + member))).isEqualTo(SocialCheck.CONFIRMED);
        assertThatCode(() -> service.consume(member)).doesNotThrowAnyException();
        assertNotConfirmed(member);
        assertThat(service.confirmSocial(token, google("g-" + member))).isEqualTo(SocialCheck.EXPIRED); // 토큰도 한 번만
    }

    @Test
    void 다른_소셜_계정이나_모르는_토큰으로는_확인되지_않는다() {
        String member = withoutEmail();
        String token = service.startSocial(member, "google");
        assertThat(service.confirmSocial(token, google("g-other"))).isEqualTo(SocialCheck.NOT_LINKED);
        assertNotConfirmed(member);
        // 번호가 같아도 제공자가 다르면 다른 계정이다
        String again = service.startSocial(member, "google");
        assertThat(service.confirmSocial(again, new SocialProfile("discord", "g-" + member, null, false))).isEqualTo(SocialCheck.NOT_LINKED);
        assertThat(service.confirmSocial(null, google("g-" + member))).isEqualTo(SocialCheck.EXPIRED);
        assertThat(service.confirmSocial("unknown", google("g-" + member))).isEqualTo(SocialCheck.EXPIRED);
        assertNotConfirmed(member);
    }

    @Test
    void 이메일이_있거나_연결하지_않은_소셜_계정으로는_시작할_수_없다() {
        assertThatThrownBy(() -> service.startSocial(me, "google")).extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> service.startSocial(withoutEmail(), "discord")).extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> service.sendCode(withoutEmail())).extracting("errorCode").isEqualTo(ErrorCode.EMAIL_NOT_SET);
    }
}
