package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationLog;
import org.example.stockradar.feature.notification.entity.NotificationStatus;
import org.example.stockradar.feature.notification.repository.NotificationLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 채널별 알림 발송 결과를 notification_log에 남긴다 (ADR 0004).
 * 연관은 ID 참조(getReferenceById)로만 건다.
 * 이벤트 번호가 있으면 채널마다 한 줄만 두고 그 줄의 상태를 바꾼다. 번호가 없는 전 메시지는 결과마다 한 줄씩 쌓는다 (ADR 0031).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationLogService {

    private static final int ERROR_MESSAGE_MAX = 500;

    private final NotificationLogRepository notificationLogRepository;
    private final MemberRepository memberRepository;
    private final ProductStoreRepository productStoreRepository;

    /**
     * 보내기 전에 PENDING을 커밋해 둔다. 이미 보낸 이벤트면 false.
     * PENDING이나 FAILED로 남아 있으면 보냈는지 모르거나 못 보낸 것이므로 같은 줄로 다시 보낸다.
     */
    @Transactional
    public boolean start(NotificationEvent event, NotificationChannel channel) {
        NotificationLog saved = find(event, channel);
        if (saved != null && saved.getStatus() == NotificationStatus.SENT) {
            return false;
        }
        if (event.getEventId() != null) {
            record(event, channel, NotificationStatus.PENDING, null);
        }
        return true;
    }

    @Transactional
    public void recordSent(NotificationEvent event, NotificationChannel channel) {
        record(event, channel, NotificationStatus.SENT, null);
    }

    @Transactional
    public void recordFailed(NotificationEvent event, NotificationChannel channel, String errorMessage) {
        record(event, channel, NotificationStatus.FAILED, errorMessage);
    }

    private void record(NotificationEvent event, NotificationChannel channel, NotificationStatus status, String errorMessage) {
        if (event.getMemberCode() == null || event.getProductStoreId() == null || event.getNotificationType() == null) {
            log.warn("발송 이력 건너뜀: 회원, 판매처 상품 또는 알림 유형 정보 없음 (interestProductId={}, channel={})",
                    event.getInterestProductId(), channel);
            return;
        }
        NotificationLog saved = find(event, channel);
        if (saved != null) {
            saved.changeStatus(status, truncate(errorMessage));
            return;
        }
        notificationLogRepository.save(NotificationLog.builder()
                .eventId(event.getEventId())
                .member(memberRepository.getReferenceById(event.getMemberCode()))
                .productStore(productStoreRepository.getReferenceById(event.getProductStoreId()))
                .type(event.getNotificationType())
                .channel(channel)
                .status(status)
                .errorMessage(truncate(errorMessage))
                .build());
    }

    private NotificationLog find(NotificationEvent event, NotificationChannel channel) {
        return event.getEventId() == null ? null
                : notificationLogRepository.findByEventIdAndChannel(event.getEventId(), channel).orElse(null);
    }

    private static String truncate(String message) {
        return message == null || message.length() <= ERROR_MESSAGE_MAX ? message : message.substring(0, ERROR_MESSAGE_MAX);
    }
}
