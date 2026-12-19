package org.example.stockradar.feature.crawl.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.crawl.dto.CrawlSnapshotMessage;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 판매처 목록에 없는 상품의 연속 횟수를 센다 (ADR 0014).
 * 다시 수집되면 CrawlIngestService가 0으로 되돌리고, 사라졌던 상품이면 재입고로 다룬다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CrawlSnapshotService {

    private final ProductStoreRepository productStoreRepository;

    @Transactional
    public void countMissing(CrawlSnapshotMessage message) {
        Optional<TrackedModel> model = TrackedModel.fromDisplayName(message.model());
        if (model.isEmpty()) {
            log.warn("추적하지 않는 모델의 목록, 건너뜀: {}", message.model());
            return;
        }
        Set<String> listed = new HashSet<>(message.productUrls());
        List<Long> missing = productStoreRepository.findWithProductByStoreName(message.store()).stream()
                .filter(ps -> model.get().matches(ps.getProduct().getProductName()))
                .filter(ps -> !listed.contains(ps.getProductUrl()))
                .map(ProductStore::getProductStoreId)
                .toList();
        if (!missing.isEmpty()) {
            productStoreRepository.increaseMissingCount(missing);
            log.info("{} '{}' 목록에 없는 상품 {}개", message.store(), message.model(), missing.size());
        }
    }
}
