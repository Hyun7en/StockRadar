package org.example.stockradar.feature.notification.entity;

import jakarta.persistence.*;
import lombok.*;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.product.entity.ProductStore;

import java.time.LocalDateTime;

/**
 * 알림 발송 이력: 누구에게, 어떤 판매처 제품 건으로, 어느 채널로, 성공했는지.
 * (기존 notifications + member_notifications + notification_logs 통합)
 * 관심 제품을 삭제해도 이력은 남도록 interest_products 대신 product_store를 참조한다.
 */
@Entity
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Table(name = "notification_log",
        indexes = @Index(name = "idx_notification_log_member_created", columnList = "member_code, created_at"),
        uniqueConstraints = @UniqueConstraint(name = "uk_notification_log_event_channel", columnNames = {"event_id", "channel"}))
public class NotificationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "notification_log_id")
    private Long notificationLogId;

    /** 이벤트 번호. 전에 남긴 이력과 번호가 없는 전 메시지는 null */
    @Column(name = "event_id", length = 36)
    private String eventId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_code", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_store_id", nullable = false)
    private ProductStore productStore;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private NotificationType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 20)
    private NotificationChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private NotificationStatus status;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void prePersist() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    /** 이미 보낸 것은 되돌리지 않는다 */
    public void changeStatus(NotificationStatus status, String errorMessage) {
        if (this.status == NotificationStatus.SENT) {
            return;
        }
        this.status = status;
        this.errorMessage = errorMessage;
    }
}
