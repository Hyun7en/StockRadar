package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.dto.ProfileUpdateRequest;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.repository.NotificationSettingRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

class MemberServiceTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final NotificationSettingRepository settings = mock(NotificationSettingRepository.class);
    private final PhoneVerificationService phone = mock(PhoneVerificationService.class);
    private final EmailVerificationService email = mock(EmailVerificationService.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final MemberService service = new MemberService(memberRepository, encoder, settings, phone, email);

    private final MemberSignupDto dto = new MemberSignupDto("new@test.com", "pw", "새회원", "01012345678");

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
    }

    @Test
    void 이미_있는_아이디면_인증을_쓰지_않고_409() {
        given(memberRepository.findByMemberId("new@test.com")).willReturn(new Member("new@test.com", "h", "a", "010", Role.MEMBER));

        assertThatThrownBy(() -> service.signUp(dto))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_MEMBER);
        verifyNoInteractions(phone, email);
    }

    private Member existing() {
        Member member = new Member("me@test.com", "hashed", "나", "01011112222", Role.MEMBER);
        given(memberRepository.findByMemberId("me@test.com")).willReturn(member);
        return member;
    }

    @Test
    void 번호가_같으면_인증_없이_이름만_바꾼다() {
        Member member = existing();

        service.updateProfile("me@test.com", new ProfileUpdateRequest(" 새이름 ", "01011112222"));

        assertThat(member.getUserName()).isEqualTo("새이름");
        verify(phone, never()).consumeVerified(any());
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
        assertThat(member.getUserName()).isEqualTo("나");
    }

    @Test
    void 번호를_비우면_인증_없이_지운다() {
        Member member = existing();

        service.updateProfile("me@test.com", new ProfileUpdateRequest("나", " "));

        assertThat(member.getMemberPhone()).isNull();
        verify(phone, never()).consumeVerified(any());
    }
}
