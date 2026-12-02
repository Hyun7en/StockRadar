package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.repository.NotificationSettingRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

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
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final MemberService service = new MemberService(memberRepository, encoder, settings, phone);

    private final MemberSignupDto dto = new MemberSignupDto("new@test.com", "pw", "새회원", "01012345678");

    @Test
    void 인증한_번호면_가입하고_기본_알림_설정을_만든다() {
        given(memberRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

        service.signUp(dto);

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
    void 이미_있는_아이디면_인증을_쓰지_않고_409() {
        given(memberRepository.findByMemberId("new@test.com")).willReturn(new Member("new@test.com", "h", "a", "010", Role.MEMBER));

        assertThatThrownBy(() -> service.signUp(dto))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_MEMBER);
        verifyNoInteractions(phone);
    }
}
