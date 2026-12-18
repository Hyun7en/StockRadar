package org.example.stockradar.feature.product.entity;

import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

/**
 * 판매처와 무관한 상품(모델) 단위. 판매처별 가격·재고는 {@link ProductStore}가 가진다.
 */
@Getter
@Setter
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "product")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "product_id")
    private Long productId;

    @Column(name = "product_name", nullable = false)
    private String productName;

    /** 판매처가 달라도 같은 상품을 묶는 기준 */
    @Column(name = "model_name", nullable = false, unique = true)
    private String modelName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @Builder.Default
    @OneToMany(mappedBy = "product")
    private List<ProductStore> productStores = new ArrayList<>();
}
