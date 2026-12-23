package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

class SocialLoginServiceTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final SocialLoginService service = new SocialLoginService(memberRepository);

    private static SocialProfile discord(String email, boolean verified) {
        return new SocialProfile("discord", "d-1", email, verified);
    }

    private static Member member(String memberId, String pw) {
        return new Member(memberId, pw, "이름", "", Role.MEMBER);
    }

    private static String errorCode(Throwable e) {
        return ((OAuth2AuthenticationException) e).getError().getErrorCode();
    }

    @Test
    void 이메일이_같은_일반_회원으로는_로그인되지_않는다() {
        given(memberRepository.findByMemberId("victim@test.com")).willReturn(member("victim@test.com", "$2a$hash"));

        assertThatThrownBy(() -> service.resolveMemberId(discord("victim@test.com", true), null))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .satisfies(e -> assertThat(errorCode(e)).isEqualTo(SocialLoginService.EMAIL_EXISTS));
        verify(memberRepository, never()).save(any());
    }

    @Test
    void 인증되지_않은_이메일은_기존_회원을_찾지_않고_제공자_ID로_새_회원을_만든다() {
        given(memberRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

        String memberId = service.resolveMemberId(discord("victim@test.com", false), null);

        assertThat(memberId).isEqualTo("discord_d-1");
        verify(memberRepository, never()).findByMemberId("victim@test.com");
        verify(memberRepository).save(argThat(m -> "d-1".equals(m.getDiscordUserId())));
    }

    @Test
    void 아이디_칸보다_긴_이메일은_쓰지_않고_제공자_ID로_새_회원을_만든다() {
        // member.member_id는 50자. 그대로 저장하면 Data too long으로 로그인이 500이 된다 (#222)
        String longEmail = "a".repeat(42) + "@test.com"; // 51자
        given(memberRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

        String memberId = service.resolveMemberId(discord(longEmail, true), null);

        assertThat(memberId).isEqualTo("discord_d-1");
        verify(memberRepository, never()).findByMemberId(longEmail);
        verify(memberRepository).save(argThat(m -> "discord_d-1".equals(m.getMemberId()) && "d-1".equals(m.getDiscordUserId())));
    }

    @Test
    void 연결된_소셜_계정이면_이메일과_상관없이_연결된_회원으로_로그인한다() {
        Member linked = member("me@test.com", "$2a$hash");
        linked.linkSocial("discord", "d-1");
        given(memberRepository.findByDiscordUserId("d-1")).willReturn(linked);

        assertThat(service.resolveMemberId(discord("other@test.com", true), null)).isEqualTo("me@test.com");
        verify(memberRepository, never()).save(any());
    }

    @Test
    void 처음_보는_인증된_이메일이면_그_이메일로_가입시키고_연결한다() {
        given(memberRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

        assertThat(service.resolveMemberId(discord("new@test.com", true), null)).isEqualTo("new@test.com");
        verify(memberRepository).save(argThat(m -> "new@test.com".equals(m.getMemberId()) && "d-1".equals(m.getDiscordUserId())));
    }

    @Test
    void 소셜로_가입하면_쓰지_않는_임의의_닉네임을_준다() {
        given(memberRepository.save(any())).willAnswer(inv -> inv.getArgument(0));
        given(memberRepository.existsByNickname(any())).willReturn(true, false); // 처음 뽑은 닉네임은 남이 쓰고 있다

        service.resolveMemberId(discord("new@test.com", true), null);

        verify(memberRepository, times(2)).existsByNickname(any());
        verify(memberRepository).save(argThat(m -> m.getNickname().matches("회원[0-9]{6}")));
    }

    @Test
    void 비밀번호_없는_예전_소셜_회원은_인증된_이메일이면_연결한다() {
        Member legacy = member("old@test.com", "");
        given(memberRepository.findByMemberId("old@test.com")).willReturn(legacy);

        assertThat(service.resolveMemberId(discord("old@test.com", true), null)).isEqualTo("old@test.com");
        assertThat(legacy.getDiscordUserId()).isEqualTo("d-1");
    }

    @Test
    void 비슷한_글자의_이메일로는_다른_회원에_연결되지_않는다() {
        // DB는 악센트를 무시하고 찾으므로 óld@test.com으로도 old@test.com 회원이 나온다 (#174)
        Member victim = member("old@test.com", "");
        given(memberRepository.findByMemberId("óld@test.com")).willReturn(victim);
        given(memberRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

        assertThat(service.resolveMemberId(discord("óld@test.com", true), null)).isEqualTo("discord_d-1");
        assertThat(victim.getDiscordUserId()).isNull();
    }

    @Test
    void 로그인한_회원이_연결을_요청하면_그_회원에_연결한다() {
        Member me = member("me@test.com", "$2a$hash");
        given(memberRepository.findByMemberId("me@test.com")).willReturn(me);

        assertThat(service.resolveMemberId(discord("whatever@test.com", false), "me@test.com")).isEqualTo("me@test.com");
        assertThat(me.getDiscordUserId()).isEqualTo("d-1");
    }

    @Test
    void 다른_회원에_연결된_소셜_계정은_연결할_수_없다() {
        Member other = member("other@test.com", "$2a$hash");
        other.linkSocial("discord", "d-1");
        Member me = member("me@test.com", "$2a$hash");
        given(memberRepository.findByDiscordUserId("d-1")).willReturn(other);
        given(memberRepository.findByMemberId("me@test.com")).willReturn(me);

        assertThatThrownBy(() -> service.resolveMemberId(discord(null, false), "me@test.com"))
                .satisfies(e -> assertThat(errorCode(e)).isEqualTo(SocialLoginService.ALREADY_LINKED));
        assertThat(me.getDiscordUserId()).isNull();
    }
}
