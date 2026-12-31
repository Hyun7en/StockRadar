package org.example.stockradar.feature.notification.service;

import net.dv8tion.jda.api.JDA;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import static org.assertj.core.api.Assertions.assertThat;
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

    @Test
    void 목표가_이하로_다시_들어온_DM에는_재입고와_가격이_함께_있다() {
        assertThat(DiscordService.restockAtTargetMessage("RTX 5070", "https://shop.test/p", "850,000원 (목표가 860,000원)"))
                .contains("목표가 이하로 다시 들어왔습니다").contains("RTX 5070").contains("850,000원 (목표가 860,000원)");
    }
}
