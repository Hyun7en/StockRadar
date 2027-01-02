package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;

/**
 * 이메일 인증번호. 휴대폰 인증(PhoneVerificationService)과 같은 방식이다.
 * 회원가입(#82): 인증을 마치면 그 이메일에 EMAIL_VERIFIED 표시를 남기고, 회원가입이 같은 이메일로 한 번 쓰고 지운다.
 * 로그인한 회원의 본인 확인(#364): 표시를 남기지 않고, 번호를 받은 일을 하면서 바로 쓴다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    static final Duration CODE_TTL = Duration.ofMinutes(10); // 메일은 문자보다 늦게 올 수 있다
    static final Duration VERIFIED_TTL = Duration.ofMinutes(10);
    /** 사이트 전체의 하루 한도. Gmail은 하루 500통까지라 재고 알림이 쓸 몫을 남긴다 (#361) */
    static final int DAILY_LIMIT = 100;
    /** 회원 한 명이 하루에 받을 수 있는 인증번호 */
    static final int MEMBER_DAILY_LIMIT = 10;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RedisTemplate<String, String> redisTemplate;
    private final RedisRateLimiter rateLimiter;
    private final TextMailService textMailService;
    private final MemberRepository memberRepository;
    private final WithdrawnAccountService withdrawnAccounts;

    public void sendCode(String email, String clientIp) {
        // 메일 폭탄·발송 남용 방지: 이메일당 5회/시간, IP당 20회/시간
        if (!rateLimiter.tryAcquire("EMAIL_CODE:" + email, 5, Duration.ofHours(1))
                || !rateLimiter.tryAcquire("EMAIL_CODE_IP:" + clientIp, 20, Duration.ofHours(1))) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "인증번호 요청이 너무 많습니다. 잠시 후 다시 시도해주세요.");
        }
        // 이미 가입한 이메일이면 메일을 보내지 않는다 (가입 요청도 같은 이유로 409를 준다)
        if (memberRepository.findByMemberId(email) != null) {
            throw new BusinessException(ErrorCode.DUPLICATE_MEMBER);
        }
        // 실제로 메일이 나갈 요청만 센다. 여러 주소와 IP로 나눠 보내도 알림 메일의 몫까지 쓰지 못한다
        if (!rateLimiter.tryAcquire("EMAIL_CODE_ALL", DAILY_LIMIT, Duration.ofDays(1))) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS,
                    "오늘 보낼 수 있는 인증 메일을 모두 보냈습니다. 로그인 화면에서 구글이나 디스코드로 가입하거나, 하루 뒤에 다시 시도해주세요.");
        }

        issue(codeKey(email), "EMAIL_VERIFY:" + email, email, "회원가입");
    }

    /** 최근에 탈퇴한 이메일이면 여기서 알린다. 번호를 맞힌 사람은 이메일의 주인이다 (#367) */
    public void verify(String email, String code) {
        use(codeKey(email), "EMAIL_VERIFY:" + email, code);
        withdrawnAccounts.requireAllowed(email);
        redisTemplate.opsForValue().set(verifiedKey(email), "1", VERIFIED_TTL);
    }

    /** 로그인한 회원의 이메일로 받는 번호를 어디에 쓰는지. 한 곳에서 받은 번호를 다른 곳에 쓸 수 없다 */
    @RequiredArgsConstructor
    public enum MemberCodePurpose {
        CREATE_PASSWORD("비밀번호 만들기"),
        WITHDRAW("회원 탈퇴");

        private final String label;
    }

    /**
     * 로그인한 회원에게 인증번호를 보낸다 (#364). 주소를 받지 않고 그 회원의 아이디로만 보낸다.
     * 가입 인증의 하루 한도와 따로 세므로, 가입 요청이 몰려도 회원은 쓸 수 있다
     */
    public void sendMemberCode(MemberCodePurpose purpose, String memberId) {
        if (!memberId.contains("@")) { // 이메일을 받지 못한 소셜 계정 (ADR 0011)
            throw new BusinessException(ErrorCode.EMAIL_NOT_SET);
        }
        if (!rateLimiter.tryAcquire("MEMBER_CODE_SEND:" + memberId, MEMBER_DAILY_LIMIT, Duration.ofDays(1))) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "인증번호는 하루에 10번까지 받을 수 있습니다. 하루 뒤에 다시 시도해주세요.");
        }
        issue(memberCodeKey(purpose, memberId), memberTryKey(purpose, memberId), memberId, purpose.label);
    }

    /** 맞으면 그 번호를 지운다 */
    public void useMemberCode(MemberCodePurpose purpose, String memberId, String code) {
        use(memberCodeKey(purpose, memberId), memberTryKey(purpose, memberId), code);
    }

    private void issue(String codeKey, String tryKey, String email, String label) {
        String code = String.valueOf(SECURE_RANDOM.nextInt(900000) + 100000);
        redisTemplate.opsForValue().set(codeKey, code, CODE_TTL);
        rateLimiter.reset(tryKey); // 새 코드 발급 시 대입 시도 횟수 초기화
        try {
            textMailService.sendMail(email, "[StockRadar] 이메일 인증번호",
                    label + " 인증번호: " + code + "\n10분 안에 입력해 주세요. 요청하지 않았다면 이 메일은 무시하세요.");
        } catch (MailException e) {
            log.warn("{} 인증 메일 발송 실패: {}", label, e.getClass().getSimpleName()); // 메시지에 주소가 들어갈 수 있어 남기지 않는다
            redisTemplate.delete(codeKey);
            throw new BusinessException(ErrorCode.NOTIFICATION_SEND_FAILED, "인증 메일을 보내지 못했습니다. 잠시 후 다시 시도해주세요.");
        }
    }

    private void use(String codeKey, String tryKey, String code) {
        // 6자리 코드 대입 방지: 5회 실패 시 해당 코드 폐기
        if (!rateLimiter.tryAcquire(tryKey, 5, CODE_TTL)) {
            redisTemplate.delete(codeKey);
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "인증 시도가 너무 많습니다. 인증번호를 다시 요청해주세요.");
        }

        String saved = redisTemplate.opsForValue().get(codeKey);
        // 같은 번호를 동시에 내도 지운 쪽 하나만 통과한다
        if (saved == null || !saved.equals(code) || !Boolean.TRUE.equals(redisTemplate.delete(codeKey))) {
            throw new BusinessException(ErrorCode.VERIFY_CODE_MISMATCH);
        }
        rateLimiter.reset(tryKey);
    }

    /** 인증 완료 표시를 쓰고 지운다. 인증하지 않았거나 만료됐으면 EMAIL_NOT_VERIFIED */
    public void consumeVerified(String email) {
        if (!Boolean.TRUE.equals(redisTemplate.delete(verifiedKey(email)))) {
            throw new BusinessException(ErrorCode.EMAIL_NOT_VERIFIED);
        }
    }

    private static String codeKey(String email) {
        return "EMAIL_VERIFY_CODE:" + email;
    }

    private static String memberCodeKey(MemberCodePurpose purpose, String memberId) {
        return "MEMBER_CODE:" + purpose + ":" + memberId;
    }

    private static String memberTryKey(MemberCodePurpose purpose, String memberId) {
        return "MEMBER_CODE_TRY:" + purpose + ":" + memberId;
    }

    private static String verifiedKey(String email) {
        return "EMAIL_VERIFIED:" + email;
    }
}
