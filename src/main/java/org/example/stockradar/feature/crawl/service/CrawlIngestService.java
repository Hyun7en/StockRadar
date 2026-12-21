package org.example.stockradar.feature.crawl.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.crawl.dto.CrawlResultMessage;
import org.example.stockradar.feature.product.entity.*;
import org.example.stockradar.feature.product.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;

/**
 * 크롤러 수집 결과를 저장한다 (기존 crawlingServer/product_store_sql.py의 규칙을 옮김).
 *
 * - product      : model_name(공백을 정리한 상품명)으로 찾고 없으면 만든다
 * - product_store: product_url로 찾고 없으면 만든다. 재고·현재가·갱신 시각을 바꾼다
 * - 품절이라 가격이 없으면 current_price는 직전 값을 유지하고 가격 이력도 남기지 않는다
 * - 가격 이력은 처음이거나 가격이 바뀌었을 때만 남긴다
 * - 재고 이력도 처음이거나 재고가 바뀌었을 때만 남긴다 (ADR 0013)
 *
 * 목록에서 사라졌던 상품이 재고 있음으로 돌아오면, 마지막으로 알린 재고를 '없음'으로 바꿔 재입고 알림이 가게 한다 (ADR 0014)
 *
 * 재고 변화 감지·알림은 여기서 하지 않는다. 저장이 커밋된 뒤 CrawlResultConsumer가 StockChangeService를 부른다 (ADR 0015).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CrawlIngestService {

    static final int MODEL_NAME_MAX_LENGTH = 255;

    private final CategoryRepository categoryRepository;
    private final StoreRepository storeRepository;
    private final ProductRepository productRepository;
    private final ProductStoreRepository productStoreRepository;
    private final PriceHistoryRepository priceHistoryRepository;
    private final StockHistoryRepository stockHistoryRepository;

    /** @return 저장한 판매처 상품 ID */
    @Transactional
    public Long ingest(CrawlResultMessage message) {
        Category category = categoryRepository.findByCategoryName(message.category())
                .orElseGet(() -> categoryRepository.save(Category.builder().categoryName(message.category()).build()));
        Store store = storeRepository.findByName(message.store())
                .orElseGet(() -> storeRepository.save(Store.builder().name(message.store()).build()));

        String modelName = toModelName(message.productName());
        Product product = productRepository.findByModelName(modelName)
                .orElseGet(() -> productRepository.save(Product.builder()
                        .productName(message.productName())
                        .modelName(modelName)
                        .category(category)
                        .build()));

        LocalDateTime crawledAt = LocalDateTime.ofInstant(message.crawledAt(), ZoneId.systemDefault());
        int availability = message.inStock() ? 1 : 0;
        ProductStore productStore = productStoreRepository.findByProductUrl(message.productUrl()).orElse(null);
        Long previousPrice;
        Integer previousAvailability;
        if (productStore == null) {
            previousPrice = null;
            previousAvailability = null;
            productStore = productStoreRepository.save(ProductStore.builder()
                    .product(product)
                    .store(store)
                    .productUrl(message.productUrl())
                    .availability(availability)
                    .currentPrice(message.price())
                    .lastUpdated(crawledAt)
                    .build());
        } else {
            previousPrice = productStore.getCurrentPrice();
            previousAvailability = productStore.getAvailability();
            productStore.setProduct(product);
            productStore.setStore(store);
            productStore.setAvailability(availability);
            if (message.price() != null) {
                productStore.setCurrentPrice(message.price());
            }
            productStore.setLastUpdated(crawledAt);
            // lastNotifiedAvailability가 null이면 아직 기준 상태가 없는 상품이라 그대로 둔다
            if (productStore.isVanished() && message.inStock() && productStore.getLastNotifiedAvailability() != null) {
                productStore.setLastNotifiedAvailability(0);
            }
            productStore.setMissingCount(0);
        }

        if (shouldRecordPrice(previousPrice, message.price())) {
            priceHistoryRepository.save(PriceHistory.builder()
                    .productStore(productStore)
                    .price(message.price())
                    .recordedAt(crawledAt)
                    .build());
        }
        if (!Objects.equals(previousAvailability, availability)) {
            stockHistoryRepository.save(StockHistory.builder()
                    .productStore(productStore)
                    .availability(availability)
                    .recordedAt(crawledAt)
                    .build());
        }
        return productStore.getProductStoreId();
    }

    /** 공백을 정리한 상품명 (VARCHAR(255)) */
    static String toModelName(String productName) {
        String normalized = String.join(" ", productName.trim().split("\\s+"));
        return normalized.length() > MODEL_NAME_MAX_LENGTH ? normalized.substring(0, MODEL_NAME_MAX_LENGTH) : normalized;
    }

    /** 가격을 알고, 처음이거나 바뀌었을 때만 이력을 남긴다 */
    static boolean shouldRecordPrice(Long previousPrice, Long price) {
        return price != null && !Objects.equals(previousPrice, price);
    }
}
