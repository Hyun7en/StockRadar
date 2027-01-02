package org.example.stockradar.feature.notification.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.CoolsmsService;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.global.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

class NotificationDeliveryServiceTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final NotificationMailService email = mock(NotificationMailService.class);
    private final CoolsmsService sms = mock(CoolsmsService.class);
    private final DiscordService discord = mock(DiscordService.class);
    private final NotificationLogService logService = mock(NotificationLogService.class);
    private final NotificationDeliveryService service =
            new NotificationDeliveryService(memberRepository, email, sms, discord, logService);

    @BeforeEach
    void notSentYet() {
        given(logService.start(any(), any())).willReturn(true);
    }

    private static NotificationEvent event(String memberId) {
        return NotificationEvent.builder()
                .memberId(memberId).interestProductId(1L).productStoreId(7L)
                .notificationType(NotificationType.STOCK_CHANGE).productName("RTX 5060").productUrl("https://x").stockStatus("재고 있음")
                .build();
    }

    private Member member() {
        Member member = new Member("user@test.com", "pw", "유저", "01012345678", Role.MEMBER);
        member.linkSocial("discord", "123456789012345678");
        ReflectionTestUtils.setField(member, "memberCode", 5L);
        given(memberRepository.findByMemberId("user@test.com")).willReturn(member);
        return member;
    }

    /** 회원 정보로 수신자를 채운 알림. 이력에는 이것이 남아야 한다 */
    private static NotificationEvent filled(NotificationEvent event) {
        return event.toBuilder().memberCode(5L).emailAddress("user@test.com").phoneNumber("01012345678").discordUserId("123456789012345678").build();
    }

    @Test
    void 회원_정보로_채널별_수신자를_채워_보내고_SENT를_남긴다() {
        member();
        given(email.sendEmailNotification(any(), any(), any(), any(), any())).willReturn(true);
        given(sms.sendSmsNotification(any(), any(), any(), any(), any())).willReturn(true);

        NotificationEvent e = event("user@test.com");
        service.deliver(NotificationChannel.EMAIL, e);
        service.deliver(NotificationChannel.SMS, e);
        service.deliver(NotificationChannel.DISCORD, e);

        verify(email).sendEmailNotification(eq("user@test.com"), eq(NotificationType.STOCK_CHANGE), eq("RTX 5060"), eq("https://x"), eq("재고 있음"));
        verify(sms).sendSmsNotification(eq(NotificationType.STOCK_CHANGE), eq("01012345678"), any(), any(), any());
        verify(discord).sendDirectMessageNotification(eq(NotificationType.STOCK_CHANGE), eq("123456789012345678"), any(), any(), any());
        verify(logService).recordSent(filled(e), NotificationChannel.EMAIL);
        verify(logService).recordSent(filled(e), NotificationChannel.SMS);
        verify(logService).recordSent(filled(e), NotificationChannel.DISCORD);
    }

    @Test
    void 수신자_정보가_없으면_보내지_않고_FAILED만_남긴다() {
        // 소셜 로그인 회원: 전화번호 "", Discord 미연결, 아이디가 이메일 형식이 아님
        given(memberRepository.findByMemberId("discord_123")).willReturn(new Member("discord_123", "", "유저", "", Role.MEMBER));

        for (NotificationChannel channel : new NotificationChannel[]{NotificationChannel.EMAIL, NotificationChannel.SMS, NotificationChannel.DISCORD}) {
            service.deliver(channel, event("discord_123"));
            verify(logService).recordFailed(any(), eq(channel), contains("수신자 정보 없음"));
        }
        verifyNoInteractions(email, sms, discord);
        verify(logService, never()).recordSent(any(), any());
    }

    @Test
    void 알림_유형이_없으면_보내지_않고_재시도하지_않을_예외를_던진다() {
        member();
        for (NotificationChannel channel : new NotificationChannel[]{NotificationChannel.EMAIL, NotificationChannel.SMS, NotificationChannel.DISCORD}) {
            NotificationEvent noType = event("user@test.com").toBuilder().notificationType(null).build();

            assertThatThrownBy(() -> service.deliver(channel, noType))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode().getHttpStatus()).isEqualTo(400);
        }
        verifyNoInteractions(email, sms, discord, logService);
    }

    @Test
    void 이미_보낸_이벤트면_다시_보내지_않는다() {
        member();
        given(logService.start(any(), any())).willReturn(false);

        for (NotificationChannel channel : new NotificationChannel[]{NotificationChannel.EMAIL, NotificationChannel.SMS, NotificationChannel.DISCORD}) {
            service.deliver(channel, event("user@test.com"));
        }
        verifyNoInteractions(email, sms, discord);
        verify(logService, never()).recordSent(any(), any());
    }

    @Test
    void 발송에_실패하면_SENT를_남기지_않고_예외를_던진다() {
        member();
        given(email.sendEmailNotification(any(), any(), any(), any(), any())).willReturn(false);
        willThrow(new IllegalStateException("Unknown User")).given(discord)
                .sendDirectMessageNotification(any(), any(), any(), any(), any());

        assertThatThrownBy(() -> service.deliver(NotificationChannel.EMAIL, event("user@test.com")))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.deliver(NotificationChannel.DISCORD, event("user@test.com")))
                .isInstanceOf(IllegalStateException.class);
        verify(logService, never()).recordSent(any(), any());
        verify(logService, never()).recordFailed(any(), any(), any());  // 최종 실패 기록은 재시도 후 recordFailure
    }

    @Test
    void 최종_실패는_회원_번호를_채워_FAILED로_남긴다() {
        member();
        NotificationEvent e = event("user@test.com");

        service.recordFailure(NotificationChannel.SMS, e, "SMS 전송 실패");

        verify(logService).recordFailed(filled(e), NotificationChannel.SMS, "SMS 전송 실패");
    }

    @Test
    void 회원이_없으면_아무것도_하지_않는다() {
        service.deliver(NotificationChannel.EMAIL, event("gone@test.com"));

        verifyNoInteractions(email, sms, discord, logService);
    }

    @Test
    void 디스코드를_연결하면_DM_알림_대상_ID가_된다() {
        Member member = new Member("user@test.com", "pw", "유저", null, Role.MEMBER);

        member.linkSocial("discord", "111");

        assertThat(member.getDiscordUserId()).isEqualTo("111");
        assertThat(member.linkedProviders()).containsExactly("discord");
    }
}
