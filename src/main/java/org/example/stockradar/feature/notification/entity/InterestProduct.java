package org.example.stockradar.feature.notification.entity;

import jakarta.persistence.*;
import lombok.*;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.product.entity.ProductStore;
import java.time.LocalDateTime;

/**
 * @author Hyun7en
 */

//관심 제품
@Entity
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Table(name = "interest_products",
        uniqueConstraints = @UniqueConstraint(name = "uk_interest_member_product_store", columnNames = {"member_code", "product_store_id"}))
public class InterestProduct {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 관심 제품 등록 사용자
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_code", nullable = false)
    private Member member;

    // 판매처별 제품 (특정 판매처의 특정 제품을 추적)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_store_id", nullable = false)
    private ProductStore productStore;

    /** 이 가격 이하가 되면 알린다. null이면 끔 (#162) */
    @Column(name = "target_price")
    private Long targetPrice;

    /** 목표가 알림을 보낸 시각. null이면 아직 알리지 않았다 */
    @Column(name = "target_notified_at")
    private LocalDateTime targetNotifiedAt;

    /** 목표가를 바꾸면 이미 알렸더라도 새 목표가로 다시 알린다 */
    public void changeTargetPrice(Long targetPrice) {
        this.targetPrice = targetPrice;
        this.targetNotifiedAt = null;
    }

    /** 지금 재고가 있고 가격이 목표가 이하인지 */
    public boolean isBuyableAtTarget() {
        Long price = productStore.getCurrentPrice();
        return productStore.getAvailability() == 1 && targetPrice != null && price != null && price <= targetPrice;
    }

    public void markTargetNotified() {
        this.targetNotifiedAt = LocalDateTime.now();
    }

    public void clearTargetNotified() {
        this.targetNotifiedAt = null;
    }

    // 생성 시각 (audit 용)
    private LocalDateTime createdAt;

    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
    }
}

