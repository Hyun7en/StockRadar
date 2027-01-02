package org.example.stockradar.feature.notification.dto;

import lombok.Builder;

/**
 * @author Hyun7en
 */

@Builder
public record NotificationSettingsDto(
        boolean emailNotification,
        boolean smsNotification,
        boolean discordNotification) {
}

//세팅 설정 NotificationEvent의 List<NotificationChannel> channels에 전달