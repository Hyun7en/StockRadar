package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.dto.NotificationSettingsDto;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationSetting;
import org.example.stockradar.feature.notification.repository.NotificationSettingRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 회원별 알림 채널 설정(EMAIL / SMS / DISCORD) 조회·변경 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationSettingService {

    private final NotificationSettingRepository notificationSettingRepository;
    private final MemberRepository memberRepository;

    /**
     * 알림을 받을 채널. 모두 껐으면 빈 목록이고 알리지 않는다 (#175).
     * 소셜 로그인으로 가입하면 설정 행이 없다. 저장한 적이 없는 회원은 일반 가입의 기본값과 같이 이메일로 받는다.
     */
    @Transactional(readOnly = true)
    public List<NotificationChannel> getActiveChannels(String memberId) {
        List<NotificationSetting> settings = notificationSettingRepository.findByMember_MemberId(memberId);
        if (settings.isEmpty()) {
            return List.of(NotificationChannel.EMAIL);
        }
        return settings.stream().filter(NotificationSetting::isEnabled).map(NotificationSetting::getChannel).toList();
    }

    /**
     * 채널마다 켬·끔을 저장한다. 있던 행은 고치고 없는 채널만 넣는다 (#218).
     * 회원 행을 잠가 같은 회원의 저장을 하나씩 처리한다. 지우고 다시 넣으면 동시에 저장할 때 행이 겹치거나 한쪽이 실패했다.
     *
     * @param memberId    회원 식별자
     * @param settingsDto 알림 설정 DTO
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateSettings(String memberId, NotificationSettingsDto settingsDto) {
        Member member = memberRepository.findForUpdateByMemberId(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
        Map<NotificationChannel, NotificationSetting> existing = new EnumMap<>(NotificationChannel.class);
        notificationSettingRepository.findByMember_MemberId(memberId).forEach(s -> existing.put(s.getChannel(), s));

        Map<NotificationChannel, Boolean> wanted = Map.of(
                NotificationChannel.EMAIL, settingsDto.isEmailNotification(),
                NotificationChannel.SMS, settingsDto.isSmsNotification(),
                NotificationChannel.DISCORD, settingsDto.isDiscordNotification());
        wanted.forEach((channel, enabled) -> {
            NotificationSetting setting = existing.get(channel);
            if (setting != null) {
                setting.changeEnabled(enabled);
            } else {
                notificationSettingRepository.save(NotificationSetting.builder().member(member).channel(channel).enabled(enabled).build());
            }
        });
        log.info("알림 설정 업데이트 완료: {}", settingsDto);
    }

    /** 화면에 보여 줄 설정. 실제로 알리는 채널(getActiveChannels)과 어긋나지 않게 거기서 만든다 */
    @Transactional(readOnly = true)
    public NotificationSettingsDto getNotificationSettings(String memberId) {
        List<NotificationChannel> active = getActiveChannels(memberId);
        return NotificationSettingsDto.builder()
                .emailNotification(active.contains(NotificationChannel.EMAIL))
                .smsNotification(active.contains(NotificationChannel.SMS))
                .discordNotification(active.contains(NotificationChannel.DISCORD))
                .build();
    }
}
