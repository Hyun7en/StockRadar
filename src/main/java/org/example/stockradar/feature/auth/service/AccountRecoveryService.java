package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.mail.MailException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** 아이디 찾기와 비밀번호 재설정 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountRecoveryService {

    static final String RESET_KEY = "PW_RESET:";
    private static final Duration RESET_TTL = Duration.ofMinutes(10);

    private final MemberRepository memberRepository;
    private final PhoneVerificationService phoneVerificationService;
    private final SmtpMailService smtpMailService;
    private final RedisTemplate<String, String> redisTemplate;
    private final PasswordEncoder passwordEncoder;
    private final RedisRateLimiter rateLimiter;
    private final LoginSessionService loginSessionService;

    /** 재설정 링크가 여는 React 화면 주소 (app.frontend-url, ADR 0010) */
    @Value("${app.frontend-url}")
    private String frontendUrl;

    /**
     * SMS 인증을 마친 번호로 가입한 아이디(이메일)를 가려서 돌려준다.
     * 번호만 알면 남의 아이디를 볼 수 있지 않도록 인증을 먼저 요구한다.
     */
    @Transactional(readOnly = true)
    public List<String> findMaskedIds(String phone) {
        phoneVerificationService.consumeVerified(phone);
        return memberRepository.findAllByMemberPhone(phone).stream()
                .map(member -> maskId(member.getMemberId()))
                .toList();
    }

    /** 가입 여부가 드러나지 않도록 없는 이메일도 성공처럼 끝낸다 */
    public void sendResetMail(String email, String clientIp) {
        Member member = memberRepository.findByMemberId(email);
        // DB는 대소문자·악센트를 무시하고 찾으므로 입력한 주소가 회원의 주소와 다를 수 있다. 찾은 회원의 주소만 쓴다 (#174)
        String address = member == null ? email : member.getMemberId();
        // 메일 발송 남용 방지
        if (!rateLimiter.tryAcquire("PW_RESET_MAIL:" + address, 3, Duration.ofHours(1))
                || !rateLimiter.tryAcquire("PW_RESET_IP:" + clientIp, 10, Duration.ofHours(1))) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
        if (member == null) {
            return;
        }
        String token = UUID.randomUUID().toString();
        redisTemplate.opsForValue().set(RESET_KEY + token, address, RESET_TTL);
        String link = frontendUrl + "/password-reset?token=" + token;
        try {
            smtpMailService.sendMail(address, "[StockRadar] 비밀번호 재설정 안내",
                    "아래 링크를 눌러 10분 안에 비밀번호를 재설정하세요:\n" + link);
        } catch (MailException e) {
            // 실패를 알리면 가입 여부가 드러나므로 없는 이메일과 같이 끝낸다 (#209)
            log.warn("비밀번호 재설정 메일 발송 실패: {}", e.getClass().getSimpleName()); // 메시지에 주소가 들어갈 수 있어 남기지 않는다
            redisTemplate.delete(RESET_KEY + token);
        }
    }

    /** 링크는 한 번만 쓸 수 있다 (토큰을 꺼내면서 지운다) */
    @Transactional
    public void resetPassword(String token, String newPassword) {
        String email = redisTemplate.opsForValue().getAndDelete(RESET_KEY + token);
        Member member = email == null ? null : memberRepository.findByMemberId(email);
        if (member == null) {
            throw new BusinessException(ErrorCode.INVALID_RESET_TOKEN);
        }
        member.changePassword(passwordEncoder.encode(newPassword));
        memberRepository.save(member);
        // 잊어버린 비밀번호로 실패하다 막힌 로그인도 풀어 준다
        rateLimiter.reset("LOGIN_FAIL:" + member.getMemberId());
        // 유출돼서 바꾼 경우를 위해 다른 기기의 로그인도 끊는다 (#111)
        loginSessionService.deleteAllSessions(member.getMemberId());
    }

    // abcdef@gmail.com → ab****@gmail.com
    static String maskId(String memberId) {
        int at = memberId.indexOf('@');
        String local = at >= 0 ? memberId.substring(0, at) : memberId;
        String domain = at >= 0 ? memberId.substring(at) : "";
        int visible = Math.min(2, local.length());
        return local.substring(0, visible) + "****" + domain;
    }
}
