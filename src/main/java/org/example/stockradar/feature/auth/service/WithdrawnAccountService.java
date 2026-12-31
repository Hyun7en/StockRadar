package org.example.stockradar.feature.auth.service;

import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.WithdrawnAccountRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * 탈퇴한 이메일과 소셜 계정으로 30일 동안 다시 가입하지 못하게 한다 (#367, ADR 0017).
 * 원래 값 대신 서버 키로 바꾼 값만 남긴다. 키 없이 바꾸면 이메일을 하나씩 넣어 보며 누가 탈퇴했는지 맞힐 수 있다
 */
@Slf4j
@Service
public class WithdrawnAccountService {

    static final int BLOCK_DAYS = 30;
    private static final int MIN_KEY_LENGTH = 32;
    private static final String HMAC = "HmacSHA256";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy년 M월 d일");

    private final WithdrawnAccountRepository accounts;
    private final SecretKeySpec key;

    /** 키가 비었거나 짧으면 앱이 뜨지 않는다 */
    public WithdrawnAccountService(WithdrawnAccountRepository accounts, @Value("${app.withdrawn-account-key}") String key) {
        Assert.state(key.length() >= MIN_KEY_LENGTH, "WITHDRAWN_ACCOUNT_KEY는 " + MIN_KEY_LENGTH + "자 이상이어야 합니다.");
        this.accounts = accounts;
        this.key = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HMAC);
    }

    /** 이 회원의 이메일과 연결한 소셜 계정을 막는다. 탈퇴와 함께 저장되거나 함께 되돌려진다 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void block(Member member) {
        List<String> hashes = new ArrayList<>(List.of(hashId(member.getMemberId())));
        if (member.getGoogleId() != null) {
            hashes.add(hashSocial("google", member.getGoogleId()));
        }
        if (member.getDiscordUserId() != null) {
            hashes.add(hashSocial("discord", member.getDiscordUserId()));
        }
        LocalDate until = LocalDate.now().plusDays(BLOCK_DAYS);
        hashes.forEach(hash -> accounts.block(hash, until));
    }

    /** 이메일로 가입할 수 있는지. 그 이메일이 본인 것인지 확인한 뒤에만 부른다 (남의 이메일이 최근에 탈퇴했는지 알려 주지 않게) */
    public void requireAllowed(String email) {
        LocalDate until = blockedUntil(List.of(hashId(email)));
        if (until != null) {
            throw blocked(until);
        }
    }

    /** 소셜 계정으로 가입할 수 있는지. 계정 번호와 아이디로 쓸 이메일을 모두 본다 */
    public void requireAllowed(SocialAccount account) {
        LocalDate until = blockedUntil(account);
        if (until != null) {
            throw blocked(until);
        }
    }

    /** 이 소셜 계정으로 다시 가입할 수 있는 날. 지금 가입할 수 있으면 null */
    public LocalDate blockedUntil(SocialAccount account) {
        return blockedUntil(List.of(hashId(account.memberId()), hashSocial(account.provider(), account.providerId())));
    }

    private LocalDate blockedUntil(List<String> hashes) {
        return accounts.findBlockedUntil(hashes, LocalDate.now());
    }

    private static BusinessException blocked(LocalDate until) {
        return new BusinessException(ErrorCode.REJOIN_BLOCKED,
                "탈퇴한 지 30일이 지나야 다시 가입할 수 있습니다. " + until.format(DAY) + "부터 가입할 수 있습니다.");
    }

    /** 아이디(이메일, 이메일이 없으면 제공자 ID로 만든 것). 대소문자만 다르면 같은 계정이다 */
    private String hashId(String memberId) {
        return hash("id:" + memberId.toLowerCase(Locale.ROOT));
    }

    private String hashSocial(String provider, String providerId) {
        return hash(provider + ":" + providerId);
    }

    private String hash(String value) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e); // 모든 자바에 있는 방식이라 일어나지 않는다
        }
    }

    /** 기한이 지난 것을 매일 지운다. 검사는 기한을 보므로 지우기 전에도 다시 가입할 수 있다 */
    @Scheduled(cron = "0 45 2 * * *")
    @Transactional
    public void deleteExpired() {
        log.info("30일 지난 탈퇴 계정 값 삭제: {}건", accounts.deleteExpired(LocalDate.now()));
    }
}
