package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;

/**
 * 회원가입용 휴대폰 인증.
 * 인증을 마치면 그 번호에 PHONE_VERIFIED 표시를 남기고, 회원가입이 같은 번호로 한 번 쓰고 지운다.
 * (예전에는 서버 세션에 번호 없이 true만 남겨서, A 번호로 인증하고 B 번호로 가입할 수 있었다)
 */
@Service
@RequiredArgsConstructor
public class PhoneVerificationService {

    static final Duration CODE_TTL = Duration.ofMinutes(3);
    static final Duration VERIFIED_TTL = Duration.ofMinutes(10);

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RedisTemplate<String, String> redisTemplate;
    private final RedisRateLimiter rateLimiter;
    private final CoolsmsService coolsmsService;

    public void sendCode(String phone, String clientIp) {
        // SMS 발송 남용(요금 소모·문자 폭탄) 방지: 번호당 5회/시간, IP당 20회/시간
        if (!rateLimiter.tryAcquire("SMS_PHONE:" + phone, 5, Duration.ofHours(1))
                || !rateLimiter.tryAcquire("SMS_IP:" + clientIp, 20, Duration.ofHours(1))) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "인증번호 요청이 너무 많습니다. 잠시 후 다시 시도해주세요.");
        }

        String code = String.valueOf(SECURE_RANDOM.nextInt(900000) + 100000);
        redisTemplate.opsForValue().set(codeKey(phone), code, CODE_TTL);
        rateLimiter.reset("SMS_VERIFY:" + phone); // 새 코드 발급 시 대입 시도 횟수 초기화
        if (!coolsmsService.sendSms(phone, "[StockRadar] 인증번호: " + code)) {
            redisTemplate.delete(codeKey(phone));
            throw new BusinessException(ErrorCode.NOTIFICATION_SEND_FAILED, "인증번호 문자를 보내지 못했습니다. 잠시 후 다시 시도해주세요.");
        }
    }

    public void verify(String phone, String code) {
        // 6자리 코드 대입 방지: 번호당 5회 실패 시 해당 코드 폐기
        if (!rateLimiter.tryAcquire("SMS_VERIFY:" + phone, 5, CODE_TTL)) {
            redisTemplate.delete(codeKey(phone));
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "인증 시도가 너무 많습니다. 인증번호를 다시 요청해주세요.");
        }

        String saved = redisTemplate.opsForValue().get(codeKey(phone));
        if (saved == null || !saved.equals(code)) {
            throw new BusinessException(ErrorCode.VERIFY_CODE_MISMATCH);
        }
        redisTemplate.delete(codeKey(phone));
        rateLimiter.reset("SMS_VERIFY:" + phone);
        redisTemplate.opsForValue().set(verifiedKey(phone), "1", VERIFIED_TTL);
    }

    /** 인증 완료 표시를 쓰고 지운다. 인증하지 않았거나 만료됐으면 PHONE_NOT_VERIFIED */
    public void consumeVerified(String phone) {
        if (!Boolean.TRUE.equals(redisTemplate.delete(verifiedKey(phone)))) {
            throw new BusinessException(ErrorCode.PHONE_NOT_VERIFIED);
        }
    }

    private static String codeKey(String phone) {
        return "PHONE_VERIFY:" + phone;
    }

    private static String verifiedKey(String phone) {
        return "PHONE_VERIFIED:" + phone;
    }
}
