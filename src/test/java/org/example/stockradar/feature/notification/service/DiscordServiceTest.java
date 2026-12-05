package org.example.stockradar.feature.notification.service;

import net.dv8tion.jda.api.JDA;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DiscordServiceTest {

    @Test
    void 봇_토큰이_없어_JDA가_없으면_발송_실패로_던진다() {
        DiscordService service = new DiscordService(new StaticListableBeanFactory().getBeanProvider(JDA.class));

        assertThatThrownBy(() -> service.sendDirectMessage("123", "hi"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOTIFICATION_SEND_FAILED);
    }
}
