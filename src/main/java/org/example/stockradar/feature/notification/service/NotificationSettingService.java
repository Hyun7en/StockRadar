package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.dto.NotificationSettingsDto;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationSetting;
import org.example.stockradar.feature.notification.repository.NotificationSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** 회원별 알림 채널 설정(EMAIL / SMS / DISCORD) 조회·변경 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationSettingService {

    private final NotificationSettingRepository notificationSettingRepository;
    private final MemberRepository memberRepository;

    /**
     * 회원의 활성화된 알림 채널 목록을 조회합니다.
     * 설정이 없거나 활성 채널이 없으면 기본 EMAIL 채널을 반환합니다.
     *
     * @param memberId 회원 식별자 (예: 이메일)
     * @return 활성화된 NotificationChannel 목록
     */
    @Transactional(readOnly = true)
    public List<NotificationChannel> getActiveChannels(String memberId) {
        List<NotificationSetting> settings = notificationSettingRepository.findByMember_MemberId(memberId);
        List<NotificationChannel> channels = new ArrayList<>();
        if (settings == null || settings.isEmpty()) {
            channels.add(NotificationChannel.EMAIL);
        } else {
            for (NotificationSetting setting : settings) {
                if (setting.isEnabled()) {
                    channels.add(setting.getChannel());
                }
            }
            if (channels.isEmpty()) {
                channels.add(NotificationChannel.EMAIL);
            }
        }
        return channels;
    }

    /**
     * 사용자 알림 채널 설정 업데이트: 기존 설정을 삭제하고, DTO 값에 따라 새롭게 저장합니다.
     *
     * @param memberId    회원 식별자
     * @param settingsDto 알림 설정 DTO
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateSettings(String memberId, NotificationSettingsDto settingsDto) {
        List<NotificationSetting> existingSettings = notificationSettingRepository.findByMember_MemberId(memberId);
        if (existingSettings != null && !existingSettings.isEmpty()) {
            notificationSettingRepository.deleteAll(existingSettings);
        }
        Member member = memberRepository.findByMemberId(memberId);
        List<NotificationSetting> newSettings = new ArrayList<>();
        newSettings.add(NotificationSetting.builder()
                .member(member)
                .channel(NotificationChannel.EMAIL)
                .enabled(settingsDto.isEmailNotification())
                .build());
        newSettings.add(NotificationSetting.builder()
                .member(member)
                .channel(NotificationChannel.SMS)
                .enabled(settingsDto.isSmsNotification())
                .build());
        newSettings.add(NotificationSetting.builder()
                .member(member)
                .channel(NotificationChannel.DISCORD)
                .enabled(settingsDto.isDiscordNotification())
                .build());
        notificationSettingRepository.saveAll(newSettings);
        log.info("알림 설정 업데이트 완료: {}", settingsDto);
    }

    /**
     * 회원의 알림 설정을 조회하여 NotificationSettingsDto로 반환합니다.
     * 설정이 없는 경우 기본값(false)을 적용합니다.
     *
     * @param memberId 회원 식별자 (예: 이메일)
     * @return NotificationSettingsDto
     */
    @Transactional(readOnly = true)
    public NotificationSettingsDto getNotificationSettings(String memberId) {
        List<NotificationSetting> settings = notificationSettingRepository.findByMember_MemberId(memberId);
        boolean emailNotification = false;
        boolean smsNotification = false;
        boolean discordNotification = false;
        if (settings != null && !settings.isEmpty()) {
            for (NotificationSetting setting : settings) {
                if (setting.getChannel() == NotificationChannel.EMAIL) {
                    emailNotification = setting.isEnabled();
                } else if (setting.getChannel() == NotificationChannel.SMS) {
                    smsNotification = setting.isEnabled();
                } else if (setting.getChannel() == NotificationChannel.DISCORD) {
                    discordNotification = setting.isEnabled();
                }
            }
        }
        NotificationSettingsDto dto = NotificationSettingsDto.builder()
                .emailNotification(emailNotification)
                .smsNotification(smsNotification)
                .discordNotification(discordNotification)
                .build();
        log.debug("알림 설정 조회 결과: {}", dto);
        return dto;
    }
}
