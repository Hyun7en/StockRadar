package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.dto.MemberCountsDto;
import org.example.stockradar.feature.auth.dto.MemberSignupDto;
import org.example.stockradar.feature.auth.dto.ProfileResponse;
import org.example.stockradar.feature.auth.dto.ProfileUpdateRequest;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.service.EmailVerificationService.MemberCodePurpose;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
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
    private final NicknameService nicknameService;
    private final WithdrawnAccountService withdrawnAccounts;
    private final DiscordServerLeaver discordServer;

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(String memberId) {
        return toProfile(findMember(memberId));
    }

    @Transactional(readOnly = true)
    public MemberCountsDto getCounts(String memberId) {
        return memberRepository.countMine(memberId, StockFreshness.freshSince()).orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
    }

    /** 닉네임은 30일에 한 번, 남이 쓰지 않을 때만 바꾸고(NicknameService), 휴대폰 번호는 바뀔 때만 SMS 인증을 확인한다 (알림 문자가 남의 번호로 가지 않게) */
    @Transactional
    public ProfileResponse updateProfile(String memberId, ProfileUpdateRequest request) {
        // 동시에 온 두 요청이 모두 "바꾼 적 없음"을 보고 두 번 바꾸지 못하게 잠그고 읽는다
        Member member = memberRepository.findForUpdateByMemberId(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
        // 번호 인증을 쓰기 전에 봐야 닉네임 오류로 인증이 날아가지 않는다
        nicknameService.requireChangeable(member, request.nickname());
        String phone = StringUtils.hasText(request.memberPhone()) ? request.memberPhone().strip() : null;
        if (phone != null && !phone.equals(member.getMemberPhone())) {
            phoneVerificationService.consumeVerified(phone);
        }
        nicknameService.change(member, request.nickname());
        member.changePhone(phone);
        return toProfile(member);
    }

    /** 비밀번호를 바꾸고, 유출돼서 바꾼 경우를 위해 지금 쓰는 기기만 남기고 로그아웃시킨다 (#166) */
    @Transactional
    public void changePassword(String memberId, String currentPassword, String newPassword, String currentSessionId) {
        Member member = findMember(memberId);
        confirmPassword(member, currentPassword);
        member.changePassword(passwordEncoder.encode(newPassword));
        loginSessionService.deleteOtherSessions(memberId, currentSessionId);
    }

    /** 비밀번호를 만들 때 쓸 인증번호를 내 이메일로 보낸다. 메일을 보내는 동안 DB 연결을 잡지 않게 트랜잭션을 두지 않는다 (#364) */
    public void sendPasswordCode(String memberId) {
        emailVerificationService.sendMemberCode(MemberCodePurpose.CREATE_PASSWORD, findWithoutPassword(memberId).getMemberId());
    }

    /** 비밀번호가 없는 소셜 회원이 비밀번호를 만든다. 비밀번호를 바꿀 때처럼 지금 쓰는 기기만 남긴다 (#364) */
    @Transactional
    public void createPassword(String memberId, String code, String newPassword, String currentSessionId) {
        Member member = findWithoutPassword(memberId);
        emailVerificationService.useMemberCode(MemberCodePurpose.CREATE_PASSWORD, member.getMemberId(), code);
        member.changePassword(passwordEncoder.encode(newPassword));
        loginSessionService.deleteOtherSessions(memberId, currentSessionId);
    }

    private Member findWithoutPassword(String memberId) {
        Member member = findMember(memberId);
        if (member.hasPassword()) {
            throw new BusinessException(ErrorCode.PASSWORD_ALREADY_SET);
        }
        return member;
    }

    /**
     * 내 글과 댓글을 고칠 때도 비밀번호를 확인할지 (#364). 켜는 것은 바로 되고, 끄려면 비밀번호가 맞아야 한다:
     * 로그인된 채로 둔 컴퓨터에서 남이 끄고 고치면 켜 둔 뜻이 없다
     */
    @Transactional
    public ProfileResponse setConfirmWrites(String memberId, boolean enabled, String password) {
        Member member = findMember(memberId);
        if (!member.hasPassword()) {
            throw new BusinessException(ErrorCode.PASSWORD_NOT_SET);
        }
        if (!enabled && member.isConfirmWrites()) {
            confirmPassword(member, password == null ? "" : password);
        }
        member.changeConfirmWrites(enabled);
        return toProfile(member);
    }

    /** 비밀번호가 없는 회원의 마지막 소셜 계정은 끊지 않는다. 끊으면 다시 로그인할 방법이 없다 (#166) */
    @Transactional
    public ProfileResponse unlinkSocial(String memberId, String provider) {
        Member member = findMember(memberId);
        if (!member.hasPassword() && member.linkedProviders().equals(List.of(provider))) {
            throw new BusinessException(ErrorCode.LAST_LOGIN_METHOD);
        }
        member.unlinkSocial(provider);
        return toProfile(member);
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

    private ProfileResponse toProfile(Member member) {
        return ProfileResponse.from(member, member.getDiscordUserId() != null && discordServer.isAvailable());
    }

    // 회원가입
    public void signUp(MemberSignupDto signupDto) {
        // 중복 체크
        if (memberRepository.findByMemberId(signupDto.memberId()) != null) {
            throw new BusinessException(ErrorCode.DUPLICATE_MEMBER);
        }
        nicknameService.requireFree(signupDto.nickname(), null);
        // 이 이메일과, 번호를 적었으면 그 번호로 인증을 마쳤는지 (중복 검사 뒤에 써야 중복 오류로 인증이 날아가지 않는다)
        emailVerificationService.consumeVerified(signupDto.memberId());
        withdrawnAccounts.requireAllowed(signupDto.memberId()); // 인증한 뒤 다른 창에서 가입하고 탈퇴했을 수 있다
        if (signupDto.memberPhone() != null) {
            phoneVerificationService.consumeVerified(signupDto.memberPhone());
        }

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