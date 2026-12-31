package org.example.stockradar.feature.board.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.NicknamePolicy;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.MemberService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * 글·댓글을 쓰고 지울 때의 확인 (#215, #216, ADR 0023).
 * 비회원은 닉네임·비밀번호·링크 규칙과 작성 횟수를 보고, 비밀번호는 틀린 횟수를 세어 대입을 막는다.
 */
@Component
@RequiredArgsConstructor
public class BoardWriteGuard {

    private static final Pattern NICKNAME = Pattern.compile(NicknamePolicy.PATTERN);
    private static final Pattern LINK = Pattern.compile("https?://|www\\.", Pattern.CASE_INSENSITIVE);
    private static final int PASSWORD_MIN_LENGTH = 4;
    private static final int PASSWORD_MAX_BYTES = 72; // BCrypt는 72바이트 뒤를 읽지 않는다
    // 접속 IP는 X-Real-IP로 꾸밀 수 있다 (docs/deploy.md). IPv4·IPv6 모양이고 칼럼(45자)에 들어가는 것만 받는다
    private static final Pattern IP = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}|[0-9A-Fa-f:]*:[0-9A-Fa-f:.]*");
    private static final int IP_MAX_LENGTH = 45;

    // 비회원만 센다. 사이트 전체 한도는 IP를 꾸며 IP 한도를 피하는 경우를 막는다 (docs/deploy.md)
    private static final int POSTS_PER_IP = 5;
    private static final Duration POST_WINDOW = Duration.ofHours(1);
    private static final int COMMENTS_PER_IP = 10;
    private static final Duration COMMENT_WINDOW = Duration.ofMinutes(10);
    private static final int GUEST_WRITES_PER_SITE = 200;
    private static final Duration SITE_WINDOW = Duration.ofHours(1);
    private static final int GUEST_PASSWORD_MAX_FAILURES = 10;
    private static final Duration GUEST_PASSWORD_WINDOW = Duration.ofMinutes(15);

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final RedisRateLimiter rateLimiter;

    /** 비회원 글: 입력을 확인하고 작성 횟수를 센 뒤, 저장할 비밀번호(BCrypt)를 준다 */
    public String admitGuestPost(String nickname, String password, String ip, String title, String content) {
        checkGuest(ip, nickname, password, title, content);
        acquire("GUEST_POST_IP:" + ip, POSTS_PER_IP, POST_WINDOW, "비회원 글은 1시간에 5개까지 쓸 수 있습니다. 로그인하면 제한 없이 쓸 수 있습니다.");
        acquireSite();
        return passwordEncoder.encode(password);
    }

    /** 비회원 댓글: 입력을 확인하고 작성 횟수를 센 뒤, 저장할 비밀번호(BCrypt)를 준다 */
    public String admitGuestComment(String nickname, String password, String ip, String content) {
        checkGuest(ip, nickname, password, content);
        acquire("GUEST_COMMENT_IP:" + ip, COMMENTS_PER_IP, COMMENT_WINDOW, "비회원 댓글은 10분에 10개까지 쓸 수 있습니다. 로그인하면 제한 없이 쓸 수 있습니다.");
        acquireSite();
        return passwordEncoder.encode(password);
    }

    /** 비회원은 링크를 넣을 수 없다. 글을 고칠 때도 확인한다 */
    public void rejectLinks(String... texts) {
        for (String text : texts) {
            if (text != null && LINK.matcher(text).find()) {
                throw new BusinessException(ErrorCode.GUEST_LINK_NOT_ALLOWED);
            }
        }
    }

    /**
     * 비회원 글·댓글의 비밀번호. target(예: BOARD:7)마다 틀린 횟수를 센다.
     * 비밀번호가 없거나 비어 있으면 틀린 것이다 (비밀번호 없는 소셜 회원 규칙과 섞이지 않게)
     */
    public boolean matchesGuest(String target, String rawPassword, String hash) {
        String key = "GUEST_PW_FAIL:" + target;
        if (rateLimiter.isBlocked(key, GUEST_PASSWORD_MAX_FAILURES)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "비밀번호를 여러 번 틀렸습니다. 15분 뒤에 다시 시도해 주세요.");
        }
        if (!StringUtils.hasLength(rawPassword) || !passwordEncoder.matches(rawPassword, hash)) {
            rateLimiter.tryAcquire(key, GUEST_PASSWORD_MAX_FAILURES, GUEST_PASSWORD_WINDOW);
            return false;
        }
        rateLimiter.reset(key);
        return true;
    }

    /**
     * 회원 글·댓글을 지울 때의 계정 비밀번호 (#216). 비밀번호 변경·탈퇴와 같은 실패 횟수를 쓴다.
     * 소셜 로그인으로만 가입해 비밀번호가 없는 회원은 확인하지 않는다 (#168)
     */
    public boolean matchesMember(Member member, String rawPassword) {
        if (!member.hasPassword()) {
            return true;
        }
        String key = MemberService.CONFIRM_FAIL_KEY + member.getMemberId();
        if (rateLimiter.isBlocked(key, MemberService.CONFIRM_MAX_FAILURES)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "비밀번호를 여러 번 틀렸습니다. 잠시 후 다시 시도해주세요.");
        }
        if (rawPassword == null || !passwordEncoder.matches(rawPassword, member.getMemberPw())) {
            rateLimiter.tryAcquire(key, MemberService.CONFIRM_MAX_FAILURES, MemberService.CONFIRM_WINDOW);
            return false;
        }
        rateLimiter.reset(key);
        return true;
    }

    /**
     * 회원이 자기 글이나 댓글을 고칠 때. 고칠 때도 확인하도록 켜 둔 회원만 계정 비밀번호를 본다 (#364).
     * 보내지 않은 것은 틀린 횟수에 세지 않는다: 비밀번호를 맞혀 본 것이 아니라 켜기 전에 연 화면이 보낸 것이다
     */
    public void confirmEdit(Member member, String rawPassword) {
        if (!member.isConfirmWrites()) {
            return;
        }
        if (!StringUtils.hasLength(rawPassword)) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH,
                    "고칠 때도 비밀번호를 확인하도록 켜 두었습니다. 쓴 내용을 복사해 두고 수정을 다시 눌러 주세요.");
        }
        if (!matchesMember(member, rawPassword)) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH, "비밀번호가 올바르지 않습니다.");
        }
    }

    static void checkIp(String ip) {
        if (ip == null || ip.length() > IP_MAX_LENGTH || !IP.matcher(ip).matches()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "접속 IP를 확인하지 못했습니다.");
        }
    }

    // 순서: 입력 → IP별 → 사이트 전체. 이미 막힌 요청이 사이트 전체 횟수를 쓰지 않게 한다
    private void checkGuest(String ip, String nickname, String password, String... texts) {
        checkIp(ip);
        if (nickname == null || !NICKNAME.matcher(nickname).matches()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, NicknamePolicy.MESSAGE);
        }
        if (password == null || password.length() < PASSWORD_MIN_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > PASSWORD_MAX_BYTES) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "비밀번호는 4자 이상, 영문 기준 72자 이하로 써 주세요.");
        }
        rejectLinks(texts);
        if (memberRepository.existsByNickname(nickname)) {
            throw new BusinessException(ErrorCode.DUPLICATE_NICKNAME, "회원이 쓰는 닉네임입니다. 다른 닉네임을 써 주세요.");
        }
    }

    private void acquire(String key, int limit, Duration window, String message) {
        if (!rateLimiter.tryAcquire(key, limit, window)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, message);
        }
    }

    private void acquireSite() {
        acquire("GUEST_WRITE_ALL", GUEST_WRITES_PER_SITE, SITE_WINDOW,
                "지금은 비회원 글이 많아 잠시 쓸 수 없습니다. 로그인하면 바로 쓸 수 있습니다.");
    }
}
