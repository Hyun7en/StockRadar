package org.example.stockradar.feature.product.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 판매처별 재고 변화 이력. 재고가 바뀔 때만 저장하고 1년이 지나면 삭제한다 (ADR 0013).
 */
@Getter
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "stock_history",
        indexes = @Index(name = "idx_stock_history_store_recorded", columnList = "product_store_id, recorded_at"))
public class StockHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "stock_history_id")
    private Long stockHistoryId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_store_id", nullable = false)
    private ProductStore productStore;

    /** 0: 재고 없음, 1: 재고 있음 */
    @Column(name = "availability", nullable = false)
    private Integer availability;

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;
}
