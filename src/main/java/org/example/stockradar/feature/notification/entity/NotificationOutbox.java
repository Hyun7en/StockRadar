package org.example.stockradar.feature.notification.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** 아직 발행하지 않은 알림. 관심 제품과 종류마다 하나만 있고, 발행하면 지운다 (ADR 0032) */
@Entity
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Table(name = "notification_outbox",
        uniqueConstraints = @UniqueConstraint(name = "uk_notification_outbox_interest_type", columnNames = {"interest_product_id", "type"}))
public class NotificationOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "notification_outbox_id")
    private Long notificationOutboxId;

    /** 다시 발행해도 같아서, 이미 나간 알림은 받는 쪽이 거른다 (ADR 0031) */
    @Column(name = "event_id", nullable = false, length = 36)
    private String eventId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "interest_product_id", nullable = false)
    private InterestProduct interestProduct;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private NotificationType type;

    /** 알릴 재고 (0: 없음, 1: 있음). 재고 알림만 있다 */
    @Column(name = "availability")
    private Integer availability;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
