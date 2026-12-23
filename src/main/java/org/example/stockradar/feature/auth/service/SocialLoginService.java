package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.EmailAddress;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 소셜 로그인 → 회원 결정 (#80).
 * 소셜 계정은 제공자 고유 ID로 식별하고, 이메일이 같다는 이유만으로 기존 회원에 로그인시키지 않는다.
 * 실패는 OAuth2AuthenticationException으로 던져야 OAuth2 로그인 실패 핸들러로 간다.
 */
@Service
@RequiredArgsConstructor
public class SocialLoginService {

    /** 인증된 이메일이 비밀번호로 가입한 회원과 같음 → 그 계정으로 로그인한 뒤 연결해야 한다 */
    public static final String EMAIL_EXISTS = "email_exists";
    /** 이 소셜 계정이 이미 다른 회원에 연결되어 있다 */
    public static final String ALREADY_LINKED = "already_linked";
    /** 연결을 요청한 회원이 없다 */
    public static final String LINK_FAILED = "link_failed";

    private final MemberRepository memberRepository;

    /**
     * @param linkingMemberId 로그인한 회원이 내 정보에서 연결을 요청했으면 그 회원 아이디, 아니면 null
     * @return 로그인시킬 회원 아이디
     */
    @Transactional
    public String resolveMemberId(SocialProfile profile, String linkingMemberId) {
        Member linked = findLinked(profile);

        if (linkingMemberId != null) {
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

        if (linked != null) {
            return linked.getMemberId();
        }

        // 처음 보는 소셜 계정: 인증된 이메일만 아이디로 쓰고, 아니면 제공자 ID로 아이디를 만든다.
        // ASCII 밖 글자가 있으면 비슷한 주소의 다른 회원이 찾아질 수 있어 이메일을 쓰지 않는다 (#174)
        // 아이디 칸(50자)보다 긴 이메일도 쓰지 않는다 (#222)
        String email = EmailAddress.normalize(profile.email());
        String memberId = profile.emailVerified() && email != null && EmailAddress.isAscii(email)
                && email.length() <= EmailAddress.MAX_LENGTH
                ? email
                : profile.provider() + "_" + profile.providerId();
        Member existing = memberRepository.findByMemberId(memberId);
        if (existing != null) {
            // 비밀번호로 가입한 회원은 이메일 소유를 확인하지 않았으므로 합치지 않는다.
            // 비밀번호가 없는 회원은 예전 소셜 로그인이 만든 계정이라 같은 사람 → 연결 (제공자 ID로 만든 아이디도 같은 사람)
            if (existing.hasPassword()) {
                throw error(EMAIL_EXISTS);
            }
            existing.linkSocial(profile.provider(), profile.providerId());
            memberRepository.save(existing);
            return existing.getMemberId();
        }

        Member member = new Member(memberId, "", newNickname(), "", Role.MEMBER);
        member.linkSocial(profile.provider(), profile.providerId());
        memberRepository.save(member);
        return memberId;
    }

    /** 소셜로 가입한 회원의 첫 닉네임. 제공자가 주는 이름은 실명일 수 있어 쓰지 않는다 (#199) */
    private String newNickname() {
        String nickname;
        do {
            nickname = "회원" + ThreadLocalRandom.current().nextInt(100_000, 1_000_000);
        } while (memberRepository.existsByNickname(nickname));
        return nickname;
    }

    private Member findLinked(SocialProfile profile) {
        return switch (profile.provider()) {
            case "discord" -> memberRepository.findByDiscordUserId(profile.providerId());
            case "google" -> memberRepository.findByGoogleId(profile.providerId());
            case "naver" -> memberRepository.findByNaverId(profile.providerId());
            default -> throw error("unsupported_provider");
        };
    }

    private static OAuth2AuthenticationException error(String code) {
        return new OAuth2AuthenticationException(new OAuth2Error(code), code);
    }
}
