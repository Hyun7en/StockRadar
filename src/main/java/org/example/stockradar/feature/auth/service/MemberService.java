package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.dto.ProfileResponse;
import org.example.stockradar.feature.auth.dto.ProfileUpdateRequest;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.transaction.annotation.Transactional;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationSetting;
import org.example.stockradar.feature.notification.repository.NotificationSettingRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MemberService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final NotificationSettingRepository notificationSettingRepository;
    private final PhoneVerificationService phoneVerificationService;
    private final EmailVerificationService emailVerificationService;

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(String memberId) {
        return ProfileResponse.from(findMember(memberId));
    }

    /** 이름은 그대로 바꾸고, 휴대폰 번호는 바뀔 때만 SMS 인증을 확인한다 (알림 문자가 남의 번호로 가지 않게) */
    @Transactional
    public ProfileResponse updateProfile(String memberId, ProfileUpdateRequest request) {
        Member member = findMember(memberId);
        String phone = StringUtils.hasText(request.memberPhone()) ? request.memberPhone().strip() : null;
        if (phone != null && !phone.equals(member.getMemberPhone())) {
            phoneVerificationService.consumeVerified(phone);
        }
        member.setUserName(request.userName().strip());
        member.setMemberPhone(phone);
        return ProfileResponse.from(member);
    }

    private Member findMember(String memberId) {
        Member member = memberRepository.findByMemberId(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        return member;
    }

    // 회원가입
    public void signUp(MemberSignupDto signupDto) {
        // 중복 체크
        if (memberRepository.findByMemberId(signupDto.memberId()) != null) {
            throw new BusinessException(ErrorCode.DUPLICATE_MEMBER);
        }
        // 이 이메일과 번호로 인증을 마쳤는지 (중복 검사 뒤에 써야 중복 오류로 인증이 날아가지 않는다)
        emailVerificationService.consumeVerified(signupDto.memberId());
        phoneVerificationService.consumeVerified(signupDto.memberPhone());

        // 비밀번호 해싱
        String hashedPw = passwordEncoder.encode(signupDto.memberPw());

        // 엔티티 생성
        Member member = new Member(
                signupDto.memberId(),
                hashedPw,
                signupDto.userName(),
                signupDto.memberPhone(),
                Role.MEMBER  // 회원가입 시 무조건 MEMBER
        );

        // 회원 저장
        Member savedMember = memberRepository.save(member);

        // 기본 알림 설정 생성
        List<NotificationSetting> defaultSettings = new ArrayList<>();
        defaultSettings.add(NotificationSetting.createDefaultSetting(savedMember, NotificationChannel.EMAIL));
        defaultSettings.add(NotificationSetting.createDefaultSetting(savedMember, NotificationChannel.SMS));
        defaultSettings.add(NotificationSetting.createDefaultSetting(savedMember, NotificationChannel.DISCORD));

        // 기본 알림 설정 저장
        notificationSettingRepository.saveAll(defaultSettings);
    }
}