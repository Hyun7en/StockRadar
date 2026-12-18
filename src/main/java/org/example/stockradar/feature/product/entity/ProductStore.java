package org.example.stockradar.feature.product.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 판매처별 상품: URL, 재고, 현재가, 마지막 알림 상태. (기존 stock_status + price 통합)
 */
@Getter
@Setter
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "product_store")
public class ProductStore {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "product_store_id")
    private Long productStoreId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "product_url", nullable = false, unique = true, length = 768)
    private String productUrl;

    /** 0: 재고 없음, 1: 재고 있음 */
    @Column(name = "availability", nullable = false)
    private Integer availability;

    @Column(name = "current_price")
    private Long currentPrice;

    @Column(name = "last_updated", nullable = false)
    private LocalDateTime lastUpdated;

    /** 마지막으로 알림을 보낸 시점의 재고 상태 (변화 감지용) */
    @Column(name = "last_notified_availability")
    private Integer lastNotifiedAvailability;

    @Column(name = "last_notified_at")
    private LocalDateTime lastNotifiedAt;
}
