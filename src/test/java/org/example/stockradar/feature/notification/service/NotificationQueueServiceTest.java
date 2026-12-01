package org.example.stockradar.feature.notification.service;

import org.example.stockradar.feature.auth.service.CoolsmsService;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.junit.jupiter.api.Test;

import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.*;

/** 채널별 큐 워커가 실제 전송 결과대로 발송 이력을 남기는지 (실패를 "전송 완료"로 남기지 않는지) */
class NotificationQueueServiceTest {

    private final NotificationLogService logService = mock(NotificationLogService.class);
    private final NotificationEvent event = NotificationEvent.builder()
            .productStoreId(1L).notificationType("stockChange")
            .emailAddress("user@test.com").phoneNumber("01012345678").discordUserId("123")
            .productName("RTX 5060").productUrl("https://x").stockStatus("재고 있음").build();

    @Test
    void 이메일_전송_결과대로_SENT나_FAILED를_남긴다() {
        EmailService emailService = mock(EmailService.class);
        EmailQueueService queue = new EmailQueueService(emailService, logService);

        given(emailService.sendEmailNotification(any(), any(), any(), any(), any())).willReturn(true);
        queue.send(event);
        verify(logService).recordSent(event, NotificationChannel.EMAIL);

        given(emailService.sendEmailNotification(any(), any(), any(), any(), any())).willReturn(false);
        queue.send(event);
        verify(logService).recordFailed(eq(event), eq(NotificationChannel.EMAIL), anyString());
    }

    @Test
    void SMS_전송_중_예외는_FAILED로_남긴다() {
        CoolsmsService coolsmsService = mock(CoolsmsService.class);
        SmsQueueService queue = new SmsQueueService(coolsmsService, logService);
        given(coolsmsService.sendSmsNotification(any(), any(), any(), any(), any()))
                .willThrow(new IllegalStateException("잔액 부족"));

        queue.send(event);

        verify(logService).recordFailed(event, NotificationChannel.SMS, "잔액 부족");
        verify(logService, never()).recordSent(any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void Discord는_콜백_결과로_남긴다() {
        DiscordService discordService = mock(DiscordService.class);
        DiscordQueueService queue = new DiscordQueueService(discordService, logService);

        willAnswer(inv -> { ((Runnable) inv.getArgument(5)).run(); return null; })
                .given(discordService).sendDirectMessageNotification(any(), eq("123"), any(), any(), any(), any(), any());
        queue.send(event);
        verify(logService).recordSent(event, NotificationChannel.DISCORD);

        willAnswer(inv -> { ((Consumer<String>) inv.getArgument(6)).accept("DM 전송 실패: 차단됨"); return null; })
                .given(discordService).sendDirectMessageNotification(any(), eq("123"), any(), any(), any(), any(), any());
        queue.send(event);
        verify(logService).recordFailed(event, NotificationChannel.DISCORD, "DM 전송 실패: 차단됨");
    }
}
