package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationLog;
import org.example.stockradar.feature.notification.entity.NotificationStatus;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.NotificationLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 채널별 알림 발송 결과를 notification_log에 남긴다 (ADR 0004).
 * 큐 워커·Discord 콜백 스레드에서 호출되므로 연관은 ID 참조(getReferenceById)로만 건다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationLogService {

    private static final int ERROR_MESSAGE_MAX = 500;

    private final NotificationLogRepository notificationLogRepository;
    private final MemberRepository memberRepository;
    private final ProductStoreRepository productStoreRepository;

    @Transactional
    public void recordSent(NotificationEvent event, NotificationChannel channel) {
        record(event, channel, NotificationStatus.SENT, null);
    }

    @Transactional
    public void recordFailed(NotificationEvent event, NotificationChannel channel, String errorMessage) {
        record(event, channel, NotificationStatus.FAILED, errorMessage);
    }

    private void record(NotificationEvent event, NotificationChannel channel, NotificationStatus status, String errorMessage) {
        if (event.getMemberCode() == null || event.getProductStoreId() == null) {
            log.warn("발송 이력 건너뜀: 회원 또는 판매처 상품 정보 없음 (interestProductId={}, channel={})",
                    event.getInterestProductId(), channel);
            return;
        }
        notificationLogRepository.save(NotificationLog.builder()
                .member(memberRepository.getReferenceById(event.getMemberCode()))
                .productStore(productStoreRepository.getReferenceById(event.getProductStoreId()))
                .type(toType(event.getNotificationType()))
                .channel(channel)
                .status(status)
                .errorMessage(truncate(errorMessage))
                .build());
    }

    private static NotificationType toType(String notificationType) {
        return switch (notificationType) {
            case "stockChange" -> NotificationType.STOCK_CHANGE;
            case "targetPrice" -> NotificationType.TARGET_PRICE;
            default -> NotificationType.REGISTRATION;
        };
    }

    private static String truncate(String message) {
        return message == null || message.length() <= ERROR_MESSAGE_MAX ? message : message.substring(0, ERROR_MESSAGE_MAX);
    }
}
