package org.example.stockradar.config;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import javax.security.auth.login.LoginException;

/**
 * @author Hyun7en
 */

@Configuration
public class JdaConfig {

    @Value("${discord.bot.token}")
    private String botToken;

    /** 토큰이 비어 있으면 봇을 만들지 않는다 (디스코드 키 없이도 배포·실행 가능, DiscordService가 발송 실패로 처리) */
    @Bean
    @ConditionalOnExpression("!'${discord.bot.token:}'.isBlank()")
    public JDA jda() throws LoginException, InterruptedException {
        return JDABuilder.createDefault(botToken)
                .build()
                .awaitReady();
    }
}