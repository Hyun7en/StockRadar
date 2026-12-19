package org.example.stockradar.feature.product.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import java.time.LocalDateTime;

/**
 * 판매처별 상품: URL, 재고, 현재가, 마지막 알림 상태. (기존 stock_status + price 통합)
 * 수집(재고·가격)과 알림(마지막 알림 상태)이 같은 행을 따로 바꾸므로, 바뀐 컬럼만 저장해 서로 덮어쓰지 않게 한다.
 */
@Getter
@Setter
@Entity
@DynamicUpdate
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

    /** 판매처 목록에서 연속으로 보이지 않은 횟수. 다시 수집되면 0 (ADR 0014) */
    @Builder.Default
    @Column(name = "missing_count", nullable = false)
    private int missingCount = 0;

    /** 한두 번 빠진 것은 목록 순서가 바뀐 탓일 수 있어, 이만큼 연속으로 없을 때만 사라진 것으로 본다 */
    public static final int VANISHED_AFTER = 3;

    public boolean isVanished() {
        return missingCount >= VANISHED_AFTER;
    }
}
