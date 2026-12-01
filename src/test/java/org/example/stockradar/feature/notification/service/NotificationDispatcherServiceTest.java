package org.example.stockradar.feature.notification.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

class NotificationDispatcherServiceTest {

    private final EmailQueueService email = mock(EmailQueueService.class);
    private final SmsQueueService sms = mock(SmsQueueService.class);
    private final DiscordQueueService discord = mock(DiscordQueueService.class);
    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final NotificationLogService logService = mock(NotificationLogService.class);
    private final NotificationDispatcherService service =
            new NotificationDispatcherService(email, sms, discord, mock(WebPushService.class), memberRepository, logService);

    private static NotificationEvent event(String memberId, NotificationChannel... channels) {
        return NotificationEvent.builder()
                .memberId(memberId).interestProductId(1L)
                .channels(List.of(channels))
                .notificationType("stockChange").productName("RTX 5060").productUrl("https://x").stockStatus("재고 있음")
                .build();
    }

    @Test
    void 회원의_전화번호와_Discord_ID로_SMS와_Discord를_보낸다() {
        Member member = new Member("user@test.com", "pw", "유저", "01012345678", Role.MEMBER);
        member.linkDiscordUserId("123456789012345678");
        given(memberRepository.findByMemberId("user@test.com")).willReturn(member);

        service.dispatchNotification(event("user@test.com",
                NotificationChannel.EMAIL, NotificationChannel.SMS, NotificationChannel.DISCORD));

        ArgumentCaptor<NotificationEvent> captor = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(sms).enqueue(captor.capture());
        assertThat(captor.getValue().getPhoneNumber()).isEqualTo("01012345678");
        verify(discord).enqueue(captor.capture());
        assertThat(captor.getValue().getDiscordUserId()).isEqualTo("123456789012345678");
        verify(email).enqueue(captor.capture());
        assertThat(captor.getValue().getEmailAddress()).isEqualTo("user@test.com");
        assertThat(captor.getValue().getMemberCode()).isEqualTo(member.getMemberCode());
        verifyNoInteractions(logService);  // 결과 기록은 큐 워커가 한다
    }

    @Test
    void 수신자_정보가_없는_채널은_건너뛴다() {
        // 소셜 로그인 회원: 전화번호 "", Discord 미연결, 아이디가 이메일 형식이 아님
        Member member = new Member("discord_123", "", "유저", "", Role.MEMBER);
        given(memberRepository.findByMemberId("discord_123")).willReturn(member);

        service.dispatchNotification(event("discord_123",
                NotificationChannel.EMAIL, NotificationChannel.SMS, NotificationChannel.DISCORD));

        verify(sms, never()).enqueue(any());
        verify(discord, never()).enqueue(any());
        verify(email, never()).enqueue(any());
        // 건너뛴 채널도 발송 실패로 이력에 남는다
        verify(logService).recordFailed(any(), eq(NotificationChannel.SMS), contains("수신자 정보 없음"));
        verify(logService).recordFailed(any(), eq(NotificationChannel.EMAIL), contains("수신자 정보 없음"));
        verify(logService).recordFailed(any(), eq(NotificationChannel.DISCORD), contains("수신자 정보 없음"));
    }

    @Test
    void 채널_설정이_없으면_이메일로_보낸다() {
        given(memberRepository.findByMemberId("user@test.com"))
                .willReturn(new Member("user@test.com", "pw", "유저", null, Role.MEMBER));

        service.dispatchNotification(event("user@test.com"));

        verify(email).enqueue(any());
        verifyNoInteractions(sms, discord);
    }

    @Test
    void Discord_ID는_바뀐_경우에만_연결을_갱신한다() {
        Member member = new Member("user@test.com", "pw", "유저", null, Role.MEMBER);

        assertThat(member.linkDiscordUserId("111")).isTrue();
        assertThat(member.linkDiscordUserId("111")).isFalse();
        assertThat(member.linkDiscordUserId(null)).isFalse();
        assertThat(member.getDiscordUserId()).isEqualTo("111");
    }
}
