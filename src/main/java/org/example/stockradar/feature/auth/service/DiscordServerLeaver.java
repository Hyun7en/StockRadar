package org.example.stockradar.feature.auth.service;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.PermissionException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 탈퇴하면서 고른 회원을 StockRadar 디스코드 서버에서 내보낸다 (#368, ADR 0017).
 * 탈퇴가 커밋된 뒤에 하고, 실패해도 탈퇴는 그대로이며 다시 하지 않는다 (계정 번호가 남아 있지 않다)
 */
@Slf4j
@Component
public class DiscordServerLeaver {

    private final ObjectProvider<JDA> jda;
    private final Long serverId;

    /** @param serverId 비어 있으면 null이고 이 기능을 쓰지 않는다 */
    public DiscordServerLeaver(ObjectProvider<JDA> jda, @Value("${discord.server-id:}") Long serverId) {
        this.jda = jda;
        this.serverId = serverId;
    }

    /** 계정 번호가 로그에 남지 않게 toString에는 넣지 않는다 */
    record Leaving(String discordUserId) {
        @Override
        public String toString() {
            return "Leaving[]";
        }
    }

    /** 봇과 서버 번호가 설정돼 있고, 봇이 그 서버에서 회원을 내보낼 수 있는지 */
    public boolean isAvailable() {
        Guild server = findServer();
        return server != null && server.getSelfMember().hasPermission(Permission.KICK_MEMBERS);
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void leave(Leaving leaving) {
        Guild server = findServer();
        if (server == null) {
            log.warn("디스코드 서버에서 내보내지 못함: 봇이 서버에 없음");
            return;
        }
        try {
            server.kick(UserSnowflake.fromId(leaving.discordUserId())).complete();
        } catch (ErrorResponseException e) { // 서버에 없는 사람(UNKNOWN_MEMBER) 등. 메시지에는 요청 주소가 들어갈 수 있어 이유만 남긴다
            log.warn("디스코드 서버에서 내보내지 못함: {}", e.getErrorResponse());
        } catch (PermissionException e) { // 봇에 권한이 없거나, 서버 주인이나 봇보다 역할이 높은 사람
            log.warn("디스코드 서버에서 내보내지 못함: {}", e.getClass().getSimpleName());
        }
    }

    private Guild findServer() {
        JDA bot = serverId == null ? null : jda.getIfAvailable();
        return bot == null ? null : bot.getGuildById(serverId);
    }
}
