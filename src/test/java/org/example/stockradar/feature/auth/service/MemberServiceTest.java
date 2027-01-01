package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.dto.ProfileUpdateRequest;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.service.EmailVerificationService.MemberCodePurpose;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.repository.NicknameHoldRepository;
import org.example.stockradar.feature.notification.repository.NotificationSettingRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

class MemberServiceTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final NotificationSettingRepository settings = mock(NotificationSettingRepository.class);
    private final PhoneVerificationService phone = mock(PhoneVerificationService.class);
    private final EmailVerificationService email = mock(EmailVerificationService.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final LoginSessionService sessions = mock(LoginSessionService.class);
    private final RedisRateLimiter rateLimiter = mock(RedisRateLimiter.class);
    private final NicknameHoldRepository holds = mock(NicknameHoldRepository.class);
    private final WithdrawnAccountService withdrawnAccounts = mock(WithdrawnAccountService.class);
    private final DiscordServerLeaver discordServer = mock(DiscordServerLeaver.class);
    private final MemberService service = new MemberService(memberRepository, encoder, settings, phone, email, sessions, rateLimiter,
            new NicknameService(memberRepository, holds), withdrawnAccounts, discordServer);

    private final MemberSignupDto dto = new MemberSignupDto("new@test.com", "pw", "새회원", "01012345678", true);

    @Test
    void 인증한_번호면_가입하고_기본_알림_설정을_만든다() {
        given(memberRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

        service.signUp(dto);

        verify(email).consumeVerified("new@test.com");
        verify(phone).consumeVerified("01012345678");
        verify(memberRepository).save(any(Member.class));
        verify(settings).saveAll(anyList());
    }

    @Test
    void 휴대폰_번호_없이도_이메일_인증만으로_가입한다() {
        // 공개 서버는 문자를 보내지 않아 번호를 받지 않는다 (#361). 화면이 빈 글자를 보내도 번호가 없는 것으로 저장한다
        given(memberRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

        service.signUp(new MemberSignupDto("new@test.com", "pw", "새회원", " ", true));

        verify(email).consumeVerified("new@test.com");
        verifyNoInteractions(phone);
        verify(memberRepository).save(argThat((Member member) -> member.getMemberPhone() == null));
    }

    @Test
    void 인증하지_않은_번호면_저장하지_않는다() {
        willThrow(new BusinessException(ErrorCode.PHONE_NOT_VERIFIED)).given(phone).consumeVerified("01012345678");

        assertThatThrownBy(() -> service.signUp(dto))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.PHONE_NOT_VERIFIED);
        verify(memberRepository, never()).save(any());
    }

    @Test
    void 메일_인증을_안_한_이메일이면_저장하지_않는다() {
        willThrow(new BusinessException(ErrorCode.EMAIL_NOT_VERIFIED)).given(email).consumeVerified("new@test.com");

        assertThatThrownBy(() -> service.signUp(dto))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED);
        verify(memberRepository, never()).save(any());
        verifyNoInteractions(withdrawnAccounts); // 인증하지 않은 사람에게는 최근에 탈퇴한 이메일인지 알려 주지 않는다 (#367)
    }

    @Test
    void 탈퇴한_지_30일이_안_된_이메일이면_저장하지_않는다() {
        willThrow(new BusinessException(ErrorCode.REJOIN_BLOCKED)).given(withdrawnAccounts).requireAllowed("new@test.com");

        assertThatThrownBy(() -> service.signUp(dto)).extracting("errorCode").isEqualTo(ErrorCode.REJOIN_BLOCKED);
        verify(memberRepository, never()).save(any());
    }

    @Test
    void 이미_있는_아이디면_인증을_쓰지_않고_409() {
        given(memberRepository.findByMemberId("new@test.com")).willReturn(new Member("new@test.com", "h", "a", "010", Role.MEMBER));

        assertThatThrownBy(() -> service.signUp(dto))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_MEMBER);
        verifyNoInteractions(phone, email);
    }

    @Test
    void 디스코드를_연결했고_봇이_서버에_있을_때만_디스코드_서버에서_나갈_수_있다() {
        Member member = existing();
        given(discordServer.isAvailable()).willReturn(true);
        assertThat(service.getProfile("me@test.com").canLeaveDiscordServer()).isFalse();

        member.linkSocial("discord", "d-1");
        assertThat(service.getProfile("me@test.com").canLeaveDiscordServer()).isTrue();

        given(discordServer.isAvailable()).willReturn(false);
        assertThat(service.getProfile("me@test.com").canLeaveDiscordServer()).isFalse();
    }

    private Member existing() {
        Member member = new Member("me@test.com", "hashed", "나", "01011112222", Role.MEMBER);
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        given(memberRepository.findForUpdateByMemberId("me@test.com")).willReturn(Optional.of(member));
        return member;
    }

    @Test
    void 번호가_같으면_인증_없이_닉네임만_바꾼다() {
        Member member = existing();

        service.updateProfile("me@test.com", new ProfileUpdateRequest("새이름", "01011112222"));

        assertThat(member.getNickname()).isEqualTo("새이름");
        verify(phone, never()).consumeVerified(any());
    }

    @Test
    void 남이_쓰는_닉네임으로_가입하면_인증을_쓰지_않고_409() {
        given(memberRepository.existsByNickname("새회원")).willReturn(true);

        assertThatThrownBy(() -> service.signUp(dto)).extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_NICKNAME);
        verifyNoInteractions(phone, email);
        verify(memberRepository, never()).save(any());
    }

    @Test
    void 남이_쓰는_닉네임으로는_바꿀_수_없고_번호_인증도_그대로_남는다() {
        Member member = existing();
        given(memberRepository.existsByNickname("남의닉네임")).willReturn(true);

        assertThatThrownBy(() -> service.updateProfile("me@test.com", new ProfileUpdateRequest("남의닉네임", "01033334444")))
                .extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_NICKNAME);
        assertThat(member.getNickname()).isEqualTo("나");
        verifyNoInteractions(phone);
    }

    @Test
    void 내_닉네임은_대소문자만_바꿀_수_있다() {
        Member member = existing();
        member.changeNickname("radar", null);
        given(memberRepository.existsByNickname("Radar")).willReturn(true); // DB는 대소문자를 구분하지 않아 내 닉네임이 찾아진다

        service.updateProfile("me@test.com", new ProfileUpdateRequest("Radar", "01011112222"));

        assertThat(member.getNickname()).isEqualTo("Radar");
        assertThat(member.getNicknameChangedAt()).isNotNull(); // 대소문자만 바꿔도 바꾼 것으로 센다
        verifyNoInteractions(holds); // 같은 닉네임이라 막아 둘 것은 없다
    }

    @Test
    void 닉네임을_바꾼_지_30일이_안_되면_거절하고_번호_인증도_그대로_남는다() {
        Member member = existing();
        member.changeNickname(member.getNickname(), LocalDateTime.now().minusDays(29));

        assertThatThrownBy(() -> service.updateProfile("me@test.com", new ProfileUpdateRequest("새이름", "01033334444")))
                .hasMessageMatching(".* \\d{4}년 \\d{1,2}월 \\d{1,2}일부터 다시 바꿀 수 있습니다\\.")
                .extracting("errorCode").isEqualTo(ErrorCode.NICKNAME_CHANGED_RECENTLY);
        assertThat(member.getNickname()).isEqualTo("나");
        verifyNoInteractions(phone, holds);
    }

    @Test
    void 닉네임을_바꾼_지_30일이_안_돼도_번호만_고치는_것은_된다() {
        Member member = existing();
        LocalDateTime changedAt = LocalDateTime.now().minusDays(1);
        member.changeNickname(member.getNickname(), changedAt);

        service.updateProfile("me@test.com", new ProfileUpdateRequest("나", null));

        assertThat(member.getMemberPhone()).isNull();
        assertThat(member.getNicknameChangedAt()).isEqualTo(changedAt); // 바꾼 것으로 세지 않는다
        verifyNoInteractions(holds);
    }

    @Test
    void 번호를_바꾸면_그_번호의_인증을_쓴다() {
        Member member = existing();

        service.updateProfile("me@test.com", new ProfileUpdateRequest("나", "01033334444"));

        verify(phone).consumeVerified("01033334444");
        assertThat(member.getMemberPhone()).isEqualTo("01033334444");
    }

    @Test
    void 인증하지_않은_번호로는_못_바꾼다() {
        Member member = existing();
        willThrow(new BusinessException(ErrorCode.PHONE_NOT_VERIFIED)).given(phone).consumeVerified("01033334444");

        assertThatThrownBy(() -> service.updateProfile("me@test.com", new ProfileUpdateRequest("다른이름", "01033334444")))
                .extracting("errorCode").isEqualTo(ErrorCode.PHONE_NOT_VERIFIED);
        assertThat(member.getMemberPhone()).isEqualTo("01011112222");
        assertThat(member.getNickname()).isEqualTo("나");
    }

    @Test
    void 번호를_비우면_인증_없이_지운다() {
        Member member = existing();

        service.updateProfile("me@test.com", new ProfileUpdateRequest("나", " "));

        assertThat(member.getMemberPhone()).isNull();
        verify(phone, never()).consumeVerified(any());
    }

    // --- 비밀번호 변경과 소셜 연결 해제 (#166) ---

    @Test
    void 현재_비밀번호가_맞으면_바꾸고_지금_기기만_남긴다() {
        Member member = existing();
        given(encoder.matches("old-pw1", "hashed")).willReturn(true);
        given(encoder.encode("new-pw1")).willReturn("new-hashed");

        service.changePassword("me@test.com", "old-pw1", "new-pw1", "this-session");

        assertThat(member.getMemberPw()).isEqualTo("new-hashed");
        verify(sessions).deleteOtherSessions("me@test.com", "this-session");
    }

    @Test
    void 현재_비밀번호가_틀리면_바꾸지_않고_실패를_센다() {
        Member member = existing();

        assertThatThrownBy(() -> service.changePassword("me@test.com", "wrong", "new-pw1", "this-session"))
                .extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThat(member.getMemberPw()).isEqualTo("hashed");
        verify(rateLimiter).tryAcquire(eq("PW_CONFIRM_FAIL:me@test.com"), anyInt(), any());
        verifyNoInteractions(sessions);
    }

    @Test
    void 여러_번_틀렸으면_맞는_비밀번호도_잠시_막는다() {
        existing();
        given(encoder.matches("old-pw1", "hashed")).willReturn(true);
        given(rateLimiter.isBlocked(eq("PW_CONFIRM_FAIL:me@test.com"), anyInt())).willReturn(true);

        assertThatThrownBy(() -> service.changePassword("me@test.com", "old-pw1", "new-pw1", "this-session"))
                .extracting("errorCode").isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        verifyNoInteractions(sessions);
    }

    /** 소셜 로그인으로만 가입한 회원 (비밀번호가 비어 있다) */
    private Member socialOnly(String... providers) {
        Member member = new Member("social@test.com", "", "소셜", "", Role.MEMBER);
        for (String provider : providers) member.linkSocial(provider, provider + "-id");
        given(memberRepository.findByMemberId("social@test.com")).willReturn(member);
        return member;
    }

    @Test
    void 비밀번호가_있으면_소셜_계정을_모두_해제할_수_있다() {
        Member member = existing();
        member.linkSocial("google", "google-id");

        assertThat(service.unlinkSocial("me@test.com", "google").linkedProviders()).isEmpty();
        assertThat(member.getGoogleId()).isNull();
    }

    @Test
    void 비밀번호가_없으면_마지막_소셜_계정은_해제할_수_없다() {
        Member member = socialOnly("discord", "google");

        assertThat(service.unlinkSocial("social@test.com", "discord").linkedProviders()).containsExactly("google");
        assertThatThrownBy(() -> service.unlinkSocial("social@test.com", "google"))
                .extracting("errorCode").isEqualTo(ErrorCode.LAST_LOGIN_METHOD);
        assertThat(member.getGoogleId()).isEqualTo("google-id");
    }

    // --- 비밀번호 만들기와 고칠 때도 비밀번호 확인 (#364) ---

    @Test
    void 비밀번호가_없는_회원은_메일_인증번호로_비밀번호를_만들고_지금_기기만_남긴다() {
        Member member = socialOnly("google");
        given(encoder.encode("new-pw1")).willReturn("new-hashed");

        service.sendPasswordCode("social@test.com");
        service.createPassword("social@test.com", "123456", "new-pw1", "this-session");

        verify(email).sendMemberCode(MemberCodePurpose.CREATE_PASSWORD, "social@test.com");
        verify(email).useMemberCode(MemberCodePurpose.CREATE_PASSWORD, "social@test.com", "123456");
        assertThat(member.getMemberPw()).isEqualTo("new-hashed");
        verify(sessions).deleteOtherSessions("social@test.com", "this-session");
    }

    @Test
    void 인증번호가_틀리면_비밀번호를_만들지_않는다() {
        Member member = socialOnly("google");
        willThrow(new BusinessException(ErrorCode.VERIFY_CODE_MISMATCH)).given(email).useMemberCode(any(), any(), any());

        assertThatThrownBy(() -> service.createPassword("social@test.com", "000000", "new-pw1", "this-session"))
                .extracting("errorCode").isEqualTo(ErrorCode.VERIFY_CODE_MISMATCH);
        assertThat(member.hasPassword()).isFalse();
        verifyNoInteractions(sessions);
    }

    @Test
    void 이미_비밀번호가_있으면_인증번호로_새로_만들_수_없다() {
        // 로그인된 채로 둔 컴퓨터에서 지금 비밀번호를 모르는 사람이 바꾸는 길이 되지 않게 한다
        Member member = existing();

        assertThatThrownBy(() -> service.sendPasswordCode("me@test.com"))
                .extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_ALREADY_SET);
        assertThatThrownBy(() -> service.createPassword("me@test.com", "123456", "new-pw1", "this-session"))
                .extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_ALREADY_SET);
        assertThat(member.getMemberPw()).isEqualTo("hashed");
        verifyNoInteractions(email, sessions);
    }

    @Test
    void 켜는_것은_바로_되고_끄려면_비밀번호가_맞아야_한다() {
        Member member = existing();
        given(encoder.matches("my-pw1", "hashed")).willReturn(true);

        assertThat(service.setConfirmWrites("me@test.com", true, null).confirmWrites()).isTrue();

        for (String wrong : new String[]{null, "", "wrong"}) {
            assertThatThrownBy(() -> service.setConfirmWrites("me@test.com", false, wrong))
                    .extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        }
        assertThat(member.isConfirmWrites()).isTrue();
        verify(rateLimiter, times(3)).tryAcquire(eq("PW_CONFIRM_FAIL:me@test.com"), anyInt(), any());

        assertThat(service.setConfirmWrites("me@test.com", false, "my-pw1").confirmWrites()).isFalse();
    }

    @Test
    void 비밀번호가_없으면_켤_수_없다() {
        Member member = socialOnly("google");

        assertThatThrownBy(() -> service.setConfirmWrites("social@test.com", true, null))
                .extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_NOT_SET);
        assertThat(member.isConfirmWrites()).isFalse();
    }
}
