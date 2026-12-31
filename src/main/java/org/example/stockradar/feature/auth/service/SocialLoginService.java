package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * 소셜 로그인 → 회원 결정 (#80).
 * 소셜 계정은 제공자 고유 ID로 식별하고, 이메일이 같다는 이유만으로 기존 회원에 로그인시키지 않는다.
 * 로그인 중의 실패는 OAuth2AuthenticationException으로 던져야 OAuth2 로그인 실패 핸들러로 간다.
 */
@Service
@RequiredArgsConstructor
public class SocialLoginService {

    /** 인증된 이메일이 비밀번호로 가입한 회원과 같음 → 그 계정으로 로그인한 뒤 연결해야 한다 */
    public static final String EMAIL_EXISTS = "email_exists";
    /** 이 소셜 계정이 이미 다른 회원에 연결되어 있다 */
    public static final String ALREADY_LINKED = "already_linked";
    /** 탈퇴한 지 30일이 안 된 계정이다. 오류 설명에 다시 가입할 수 있는 날(yyyy-MM-dd)을 넣는다 (#367) */
    public static final String REJOIN_BLOCKED = "rejoin_blocked";
    /** 연결을 요청한 회원이 없다 */
    public static final String LINK_FAILED = "link_failed";

    private final MemberRepository memberRepository;
    private final NicknameService nicknameService;
    private final WithdrawnAccountService withdrawnAccounts;

    /**
     * @param linkingMemberId 로그인한 회원이 내 정보에서 연결을 요청했으면 그 회원 아이디, 아니면 null
     * @return 로그인시킬 회원 아이디. 처음 보는 소셜 계정이면 null이고, 가입 화면에서 register로 가입한다
     */
    @Transactional
    public String resolveMemberId(SocialProfile profile, String linkingMemberId) {
        SocialAccount account = SocialAccount.of(profile);

        if (linkingMemberId != null) {
            Member linked = findLinked(account);
            Member me = memberRepository.findByMemberId(linkingMemberId);
            if (me == null) {
                throw error(LINK_FAILED);
            }
            if (linked != null && !linked.getMemberId().equals(me.getMemberId())) {
                throw error(ALREADY_LINKED);
            }
            me.linkSocial(profile.provider(), profile.providerId());
            memberRepository.save(me);
            return me.getMemberId();
        }

        String memberId = findOrLink(account, () -> error(EMAIL_EXISTS));
        LocalDate until = memberId == null ? withdrawnAccounts.blockedUntil(account) : null;
        if (until != null) {
            throw new OAuth2AuthenticationException(new OAuth2Error(REJOIN_BLOCKED, until.toString(), null));
        }
        return memberId;
    }

    /**
     * 가입시킨다. 가입 화면을 보는 사이 이 계정의 회원이 생겼으면 새로 만들지 않고 그 회원을 쓴다 (두 번 누르기, 탭 두 개).
     * 같은 순간에 저장돼 DataIntegrityViolationException이 나면 부른 쪽이 새 트랜잭션에서 다시 부른다
     */
    @Transactional
    public String register(SocialAccount account, String nickname) {
        String existing = findOrLink(account, () -> new BusinessException(ErrorCode.DUPLICATE_MEMBER,
                "같은 이메일로 가입한 계정이 있습니다. 그 계정으로 로그인한 뒤 내 정보에서 소셜 계정을 연결해 주세요."));
        if (existing != null) {
            return existing;
        }
        withdrawnAccounts.requireAllowed(account);
        nicknameService.requireFree(nickname, null);
        Member member = new Member(account.memberId(), "", nickname, "", Role.MEMBER);
        member.linkSocial(account.provider(), account.providerId());
        memberRepository.save(member);
        return member.getMemberId();
    }

    /** 가입 화면에 채워 둘 닉네임. 제공자가 주는 이름은 실명일 수 있어 쓰지 않는다 (#199) */
    public String suggestNickname() {
        String nickname;
        do {
            nickname = "회원" + ThreadLocalRandom.current().nextInt(100_000, 1_000_000);
        } while (nicknameService.isTaken(nickname, null));
        return nickname;
    }

    /** 이 소셜 계정의 회원 아이디. 없으면 null */
    private String findOrLink(SocialAccount account, Supplier<RuntimeException> emailExists) {
        Member linked = findLinked(account);
        if (linked != null) {
            return linked.getMemberId();
        }
        Member existing = memberRepository.findByMemberId(account.memberId());
        if (existing == null) {
            return null;
        }
        // 비밀번호로 가입한 회원은 이메일 소유를 확인하지 않았으므로 합치지 않는다.
        // 비밀번호가 없는 회원은 예전 소셜 로그인이 만든 계정이라 같은 사람 → 연결 (제공자 ID로 만든 아이디도 같은 사람)
        if (existing.hasPassword()) {
            throw emailExists.get();
        }
        existing.linkSocial(account.provider(), account.providerId());
        memberRepository.save(existing);
        return existing.getMemberId();
    }

    private Member findLinked(SocialAccount account) {
        return switch (account.provider()) {
            case "discord" -> memberRepository.findByDiscordUserId(account.providerId());
            case "google" -> memberRepository.findByGoogleId(account.providerId());
            default -> throw error("unsupported_provider");
        };
    }

    private static OAuth2AuthenticationException error(String code) {
        return new OAuth2AuthenticationException(new OAuth2Error(code), code);
    }
}
