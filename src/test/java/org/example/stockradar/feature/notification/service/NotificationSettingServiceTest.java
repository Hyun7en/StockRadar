package org.example.stockradar.feature.notification.service;

import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.dto.NotificationSettingsDto;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationSetting;
import org.example.stockradar.feature.notification.repository.NotificationSettingRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class NotificationSettingServiceTest {

    private final NotificationSettingRepository settings = mock(NotificationSettingRepository.class);
    private final NotificationSettingService service = new NotificationSettingService(settings, mock(MemberRepository.class));

    private static NotificationSetting setting(NotificationChannel channel, boolean enabled) {
        return NotificationSetting.builder().channel(channel).enabled(enabled).build();
    }

    @Test
    void 켠_채널로만_알린다() {
        given(settings.findByMember_MemberId("me")).willReturn(List.of(
                setting(NotificationChannel.EMAIL, false), setting(NotificationChannel.SMS, false), setting(NotificationChannel.DISCORD, true)));

        assertThat(service.getActiveChannels("me")).containsExactly(NotificationChannel.DISCORD);
        assertThat(service.getNotificationSettings("me")).isEqualTo(new NotificationSettingsDto(false, false, true));
    }

    @Test
    void 모두_끄면_알리지_않는다() {
        given(settings.findByMember_MemberId("me")).willReturn(List.of(
                setting(NotificationChannel.EMAIL, false), setting(NotificationChannel.SMS, false), setting(NotificationChannel.DISCORD, false)));

        assertThat(service.getActiveChannels("me")).isEmpty();
        assertThat(service.getNotificationSettings("me")).isEqualTo(new NotificationSettingsDto(false, false, false));
    }

    @Test
    void 설정을_저장한_적이_없으면_이메일만_켜진_것으로_보이고_그렇게_알린다() {
        // 소셜 로그인으로 가입한 회원은 설정 행이 없다
        given(settings.findByMember_MemberId("social")).willReturn(List.of());

        assertThat(service.getActiveChannels("social")).containsExactly(NotificationChannel.EMAIL);
        assertThat(service.getNotificationSettings("social")).isEqualTo(new NotificationSettingsDto(true, false, false));
    }
}
