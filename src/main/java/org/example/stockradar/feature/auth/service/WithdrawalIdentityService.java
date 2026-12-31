package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.EmailVerificationService.MemberCodePurpose;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

/**
 * 비밀번호가 없는 소셜 회원이 탈퇴하기 전의 본인 확인 (#366, ADR 0017).
 * 이메일이 있으면 그 이메일로 받은 인증번호로, 없으면 연결한 소셜 계정으로 다시 로그인해서 확인한다.
 * 확인하면 표시를 남기고, 탈퇴가 한 번 쓰고 지운다.
 */
@Service
@RequiredArgsConstructor
public class WithdrawalIdentityService {

    static final Duration CONFIRMED_TTL = Duration.ofMinutes(10);
    /** 소셜 로그인을 다녀오는 동안 누가 확인을 시작했는지 기억하는 시간 */
    public static final Duration SOCIAL_TTL = Duration.ofMinutes(10);

    private final MemberRepository memberRepository; // MemberService를 쓰면 SecurityConfig와 서로 물려 앱이 뜨지 않는다
    private final EmailVerificationService emailVerificationService;
    private final RedisTemplate<String, String> redisTemplate;

    public void sendCode(String memberId) {
        emailVerificationService.sendMemberCode(MemberCodePurpose.WITHDRAW, findWithoutPassword(memberId).getMemberId());
    }

    public void confirmCode(String memberId, String code) {
        Member member = findWithoutPassword(memberId);
        emailVerificationService.useMemberCode(MemberCodePurpose.WITHDRAW, member.getMemberId(), code);
        confirm(member);
    }

    /** 소셜 계정으로 다시 로그인하기를 시작한다. 이메일이 있는 회원은 인증번호로만 확인한다. 돌아왔을 때 쓸 토큰을 준다 */
    public String startSocial(String memberId, String provider) {
        Member member = findWithoutPassword(memberId);
        if (member.hasEmail()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "이메일 인증번호로 확인해 주세요.");
        }
        if (!member.linkedProviders().contains(provider)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "이 계정에 연결된 소셜 계정이 아닙니다.");
        }
        String token = UUID.randomUUID().toString();
        redisTemplate.opsForValue().set(socialKey(token), member.getMemberId(), SOCIAL_TTL);
        return token;
    }

    /** 다녀온 소셜 계정이 확인을 시작한 회원의 것이면 확인된 것이다. 토큰은 한 번만 쓸 수 있다 */
    public SocialCheck confirmSocial(String token, SocialProfile profile) {
        String memberId = token == null ? null : redisTemplate.opsForValue().getAndDelete(socialKey(token));
        if (memberId == null) {
            return SocialCheck.EXPIRED;
        }
        Member member = findWithoutPassword(memberId);
        if (!member.isLinkedTo(profile.provider(), profile.providerId())) {
            return SocialCheck.NOT_LINKED;
        }
        confirm(member);
        return SocialCheck.CONFIRMED;
    }

    public enum SocialCheck { CONFIRMED, NOT_LINKED, EXPIRED }

    /** 확인한 표시를 쓰고 지운다. 확인하지 않았거나 10분이 지났으면 IDENTITY_NOT_CONFIRMED */
    void consume(String memberId) {
        if (!Boolean.TRUE.equals(redisTemplate.delete(confirmedKey(memberId)))) {
            throw new BusinessException(ErrorCode.IDENTITY_NOT_CONFIRMED);
        }
    }

    private void confirm(Member member) {
        redisTemplate.opsForValue().set(confirmedKey(member.getMemberId()), "1", CONFIRMED_TTL);
    }

    /** 비밀번호가 있는 회원은 탈퇴할 때 비밀번호로 확인하므로 여기서 할 것이 없다 */
    private Member findWithoutPassword(String memberId) {
        Member member = memberRepository.findByMemberId(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        if (member.hasPassword()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "비밀번호로 확인해 주세요.");
        }
        return member;
    }

    private static String confirmedKey(String memberId) {
        return "WITHDRAW_CONFIRMED:" + memberId;
    }

    private static String socialKey(String token) {
        return "WITHDRAW_SOCIAL:" + token;
    }
}
