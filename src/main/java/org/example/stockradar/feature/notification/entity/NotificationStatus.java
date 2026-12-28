package org.example.stockradar.feature.notification.entity;

/**
 * @author Hyun7en
 */

//알림 상태 enum
public enum NotificationStatus {
    PENDING,  // 발송을 시작했고 결과는 모른다 (ADR 0031)
    SENT,
    FAILED
}
