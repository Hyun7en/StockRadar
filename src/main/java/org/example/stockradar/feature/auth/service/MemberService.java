package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.dto.MemberCountsDto;
import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.dto.ProfileResponse;
import org.example.stockradar.feature.auth.dto.ProfileUpdateRequest;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.transaction.annotation.Transactional;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationSetting;
import org.example.stockradar.feature.notification.repository.NotificationSettingRepository;
import org.example.stockradar.feature.product.StockFreshness;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MemberService {

    /** 현재 비밀번호 확인(비밀번호 변경·탈퇴, 글·댓글 삭제 #216)이 함께 쓰는 실패 횟수 */
    public static final String CONFIRM_FAIL_KEY = "PW_CONFIRM_FAIL:";
    public static final int CONFIRM_MAX_FAILURES = 5;
    public static final Duration CONFIRM_WINDOW = Duration.ofMinutes(15);

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final NotificationSettingRepository notificationSettingRepository;
    private final PhoneVerificationService phoneVerificationService;
    private final EmailVerificationService emailVerificationService;
    private final LoginSessionService loginSessionService;
    private final RedisRateLimiter rateLimiter;

    /** 예시 데이터로 운영하는 공개 서버(ADR 0020). 가입을 받지 않는다 (ADR 0021, #209) */
    @Value("${app.demo.enabled:false}")
    private boolean demo;

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(String memberId) {
        return ProfileResponse.from(findMember(memberId));
    }

    @Transactional(readOnly = true)
    public MemberCountsDto getCounts(String memberId) {
        return memberRepository.countMine(memberId, StockFreshness.freshSince()).orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
    }

    /** 닉네임은 남이 쓰지 않을 때만 바꾸고, 휴대폰 번호는 바뀔 때만 SMS 인증을 확인한다 (알림 문자가 남의 번호로 가지 않게) */
    @Transactional
    public ProfileResponse updateProfile(String memberId, ProfileUpdateRequest request) {
        Member member = findMember(memberId);
        // 내 닉네임의 대소문자만 바꾸는 것은 중복이 아니다. 인증을 쓰기 전에 봐야 중복 오류로 인증이 날아가지 않는다
        if (!request.nickname().equalsIgnoreCase(member.getNickname())) {
            requireNewNickname(request.nickname());
        }
        String phone = StringUtils.hasText(request.memberPhone()) ? request.memberPhone().strip() : null;
        if (phone != null && !phone.equals(member.getMemberPhone())) {
            phoneVerificationService.consumeVerified(phone);
        }
        member.setNickname(request.nickname());
        member.setMemberPhone(phone);
        return ProfileResponse.from(member);
    }

    /** 비밀번호를 바꾸고, 유출돼서 바꾼 경우를 위해 지금 쓰는 기기만 남기고 로그아웃시킨다 (#166) */
    @Transactional
    public void changePassword(String memberId, String currentPassword, String newPassword, String currentSessionId) {
        Member member = findMember(memberId);
        confirmPassword(member, currentPassword);
        member.setMemberPw(passwordEncoder.encode(newPassword));
        loginSessionService.deleteOtherSessions(memberId, currentSessionId);
    }

    /** 비밀번호가 없는 회원의 마지막 소셜 계정은 끊지 않는다. 끊으면 다시 로그인할 방법이 없다 (#166) */
    @Transactional
    public ProfileResponse unlinkSocial(String memberId, String provider) {
        Member member = findMember(memberId);
        if (!member.hasPassword() && member.linkedProviders().equals(List.of(provider))) {
            throw new BusinessException(ErrorCode.LAST_LOGIN_METHOD);
        }
        member.unlinkSocial(provider);
        return ProfileResponse.from(member);
    }

    /** 로그인한 회원이 본인인지 비밀번호로 다시 확인한다. 로그인된 채로 둔 화면에서 비밀번호를 맞히지 못하게 실패를 센다 */
    void confirmPassword(Member member, String password) {
        String key = CONFIRM_FAIL_KEY + member.getMemberId();
        if (rateLimiter.isBlocked(key, CONFIRM_MAX_FAILURES)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "비밀번호를 여러 번 틀렸습니다. 잠시 후 다시 시도해주세요.");
        }
        if (!passwordEncoder.matches(password, member.getMemberPw())) {
            rateLimiter.tryAcquire(key, CONFIRM_MAX_FAILURES, CONFIRM_WINDOW);
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH, "현재 비밀번호가 올바르지 않습니다.");
        }
        rateLimiter.reset(key);
    }

    Member findMember(String memberId) {
        Member member = memberRepository.findByMemberId(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        return member;
    }

    private void requireNewNickname(String nickname) {
        if (memberRepository.existsByNickname(nickname)) {
            throw new BusinessException(ErrorCode.DUPLICATE_NICKNAME);
        }
    }

    // 회원가입
    public void signUp(MemberSignupDto signupDto) {
        if (demo) {
            throw new BusinessException(ErrorCode.SIGNUP_CLOSED);
        }
        // 중복 체크
        if (memberRepository.findByMemberId(signupDto.memberId()) != null) {
            throw new BusinessException(ErrorCode.DUPLICATE_MEMBER);
        }
        requireNewNickname(signupDto.nickname());
        // 이 이메일과 번호로 인증을 마쳤는지 (중복 검사 뒤에 써야 중복 오류로 인증이 날아가지 않는다)
        emailVerificationService.consumeVerified(signupDto.memberId());
        phoneVerificationService.consumeVerified(signupDto.memberPhone());

        // 비밀번호 해싱
        String hashedPw = passwordEncoder.encode(signupDto.memberPw());

        // 엔티티 생성
        Member member = new Member(
                signupDto.memberId(),
                hashedPw,
                signupDto.nickname(),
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