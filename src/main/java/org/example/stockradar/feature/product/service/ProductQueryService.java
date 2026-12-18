package org.example.stockradar.feature.product.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/**
 * 모델별 판매처 상품 조회 (기존 모델별 서비스 3종을 대체)
 */
@Service
@RequiredArgsConstructor
public class ProductQueryService {

    /** 재고 있는 상품 먼저, 그 안에서 가격 낮은 순. 가격 없는(품절) 상품은 뒤로 */
    private static final Comparator<ProductResponseDto> DISPLAY_ORDER = Comparator
            .comparing((ProductResponseDto p) -> p.getAvailability() == null || p.getAvailability() <= 0)
            .thenComparing(ProductResponseDto::getPrice, Comparator.nullsLast(Comparator.naturalOrder()));

    private final ProductStoreRepository productStoreRepository;

    @Transactional(readOnly = true)
    public List<ProductResponseDto> findByModel(TrackedModel model) {
        return productStoreRepository.findDtosByProductNameContaining(model.getSearchToken()).stream()
                .filter(product -> model.matches(product.getProductName()))
                .sorted(DISPLAY_ORDER)
                .toList();
    }
}
