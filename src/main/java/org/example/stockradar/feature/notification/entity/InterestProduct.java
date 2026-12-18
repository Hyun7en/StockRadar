package org.example.stockradar.feature.notification.entity;

import jakarta.persistence.*;
import lombok.*;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.product.entity.ProductStore;
import java.time.LocalDateTime;

/**
 * @author Hyun7en
 */

//관심 상품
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

    // 관심 상품 등록 사용자
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_code", nullable = false)
    private Member member;

    // 판매처별 상품 (특정 판매처의 특정 상품을 추적)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_store_id", nullable = false)
    private ProductStore productStore;

    // 생성 시각 (audit 용)
    private LocalDateTime createdAt;

    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
    }
}

