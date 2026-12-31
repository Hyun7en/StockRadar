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
 * 회원가입용 이메일 소유 확인 (#82). 휴대폰 인증(PhoneVerificationService)과 같은 방식이다.
 * 인증을 마치면 그 이메일에 EMAIL_VERIFIED 표시를 남기고, 회원가입이 같은 이메일로 한 번 쓰고 지운다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    static final Duration CODE_TTL = Duration.ofMinutes(10); // 메일은 문자보다 늦게 올 수 있다
    static final Duration VERIFIED_TTL = Duration.ofMinutes(10);
    /** 사이트 전체의 하루 한도. Gmail은 하루 500통까지라 재고 알림이 쓸 몫을 남긴다 (#361) */
    static final int DAILY_LIMIT = 100;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RedisTemplate<String, String> redisTemplate;
    private final RedisRateLimiter rateLimiter;
    private final SmtpMailService smtpMailService;
    private final MemberRepository memberRepository;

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

        String code = String.valueOf(SECURE_RANDOM.nextInt(900000) + 100000);
        redisTemplate.opsForValue().set(codeKey(email), code, CODE_TTL);
        rateLimiter.reset("EMAIL_VERIFY:" + email); // 새 코드 발급 시 대입 시도 횟수 초기화
        try {
            smtpMailService.sendMail(email, "[StockRadar] 이메일 인증번호",
                    "회원가입 인증번호: " + code + "\n10분 안에 입력해 주세요. 요청하지 않았다면 이 메일은 무시하세요.");
        } catch (MailException e) {
            log.warn("가입 인증 메일 발송 실패: {}", e.getClass().getSimpleName()); // 메시지에 주소가 들어갈 수 있어 남기지 않는다
            redisTemplate.delete(codeKey(email));
            throw new BusinessException(ErrorCode.NOTIFICATION_SEND_FAILED, "인증 메일을 보내지 못했습니다. 잠시 후 다시 시도해주세요.");
        }
    }

    public void verify(String email, String code) {
        // 6자리 코드 대입 방지: 이메일당 5회 실패 시 해당 코드 폐기
        if (!rateLimiter.tryAcquire("EMAIL_VERIFY:" + email, 5, CODE_TTL)) {
            redisTemplate.delete(codeKey(email));
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "인증 시도가 너무 많습니다. 인증번호를 다시 요청해주세요.");
        }

        String saved = redisTemplate.opsForValue().get(codeKey(email));
        if (saved == null || !saved.equals(code)) {
            throw new BusinessException(ErrorCode.VERIFY_CODE_MISMATCH);
        }
        redisTemplate.delete(codeKey(email));
        rateLimiter.reset("EMAIL_VERIFY:" + email);
        redisTemplate.opsForValue().set(verifiedKey(email), "1", VERIFIED_TTL);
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

    private static String verifiedKey(String email) {
        return "EMAIL_VERIFIED:" + email;
    }
}
