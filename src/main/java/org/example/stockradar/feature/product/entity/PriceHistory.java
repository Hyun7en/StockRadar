package org.example.stockradar.feature.product.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 판매처별 가격 변동 이력. 가격이 바뀔 때만 저장하고 1년이 지나면 삭제한다 (ADR 0013).
 */
@Getter
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "price_history",
        indexes = @Index(name = "idx_price_history_store_recorded", columnList = "product_store_id, recorded_at"))
public class PriceHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "price_history_id")
    private Long priceHistoryId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_store_id", nullable = false)
    private ProductStore productStore;

    @Column(name = "price", nullable = false)
    private Long price;

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;
}
