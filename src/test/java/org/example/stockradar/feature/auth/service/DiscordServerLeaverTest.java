package org.example.stockradar.feature.auth.service;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.SelfMember;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.HierarchyException;
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import org.example.stockradar.feature.auth.service.DiscordServerLeaver.Leaving;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** 탈퇴한 회원을 디스코드 서버에서 내보낸다 (#368). 실제 디스코드 대신 JDA를 흉내 낸다 */
@ExtendWith(OutputCaptureExtension.class)
class DiscordServerLeaverTest {

    private static final long SERVER = 100L;
    private static final String USER = "123456789012345678";

    private final JDA jda = mock(JDA.class);
    private final Guild server = mock(Guild.class);
    private final SelfMember bot = mock(SelfMember.class);
    @SuppressWarnings("unchecked")
    private final AuditableRestAction<Void> kick = mock(AuditableRestAction.class);

    private DiscordServerLeaver leaver(Long serverId) {
        return new DiscordServerLeaver(new StaticListableBeanFactory(Map.of("jda", jda)).getBeanProvider(JDA.class), serverId);
    }

    @Test
    void 설정한_서버에서만_그_계정을_내보낸다() {
        given(jda.getGuildById(SERVER)).willReturn(server);
        given(server.getSelfMember()).willReturn(bot);
        given(bot.hasPermission(Permission.KICK_MEMBERS)).willReturn(true);
        given(server.kick(UserSnowflake.fromId(USER))).willReturn(kick);

        assertThat(leaver(SERVER).isAvailable()).isTrue();
        leaver(SERVER).leave(new Leaving(USER));

        verify(kick).complete();
    }

    @Test
    void 봇이나_서버_번호가_없거나_봇이_서버에_없으면_쓸_수_없다() {
        assertThat(new DiscordServerLeaver(new StaticListableBeanFactory().getBeanProvider(JDA.class), SERVER).isAvailable()).isFalse();
        assertThat(leaver(null).isAvailable()).isFalse();
        verifyNoInteractions(jda);

        assertThat(leaver(SERVER).isAvailable()).isFalse();
        leaver(SERVER).leave(new Leaving(USER)); // 화면을 본 뒤 봇이 서버에서 빠졌어도 조용히 끝난다
    }

    @Test
    void 봇에_내보낼_권한이_없으면_쓸_수_없다() {
        given(jda.getGuildById(SERVER)).willReturn(server);
        given(server.getSelfMember()).willReturn(bot);

        assertThat(leaver(SERVER).isAvailable()).isFalse();
    }

    @Test
    void 내보내지_못하면_이유만_남기고_계정_번호는_남기지_않는다(CapturedOutput output) {
        given(jda.getGuildById(SERVER)).willReturn(server);
        ErrorResponseException notInServer = mock(ErrorResponseException.class);
        given(notInServer.getErrorResponse()).willReturn(ErrorResponse.UNKNOWN_MEMBER);
        given(kick.complete()).willThrow(notInServer);
        given(server.kick(any())).willReturn(kick)
                .willThrow(new InsufficientPermissionException(server, Permission.KICK_MEMBERS))
                .willThrow(new HierarchyException("Cannot kick the owner of a guild! " + USER));

        for (int i = 0; i < 3; i++) {
            leaver(SERVER).leave(new Leaving(USER));
        }

        assertThat(output).contains("UNKNOWN_MEMBER", "InsufficientPermissionException", "HierarchyException").doesNotContain(USER);
        assertThat(new Leaving(USER)).hasToString("Leaving[]");
    }
}
