package org.example.stockradar.feature.product.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.crawl.entity.ProductStore;
import org.example.stockradar.feature.crawl.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductALLServiceWithCache {
    private final ProductStoreRepository productStoreRepository;
    private final RedisTemplate<String, Object> redisTemplate;

    // 제품 전체 데이터 캐시 키 생성
    private String createProductCacheKey(Long productStoreId) {
        return "product-store:data:" + productStoreId;
    }

    // 캐시에서 제품 데이터 조회
    public ProductResponseDto getProductFromCache(Long productStoreId) {
        String cacheKey = createProductCacheKey(productStoreId);

        // Redis Hash에서 데이터 조회
        if (Boolean.TRUE.equals(redisTemplate.hasKey(cacheKey))) {
            String productName = (String) redisTemplate.opsForHash().get(cacheKey, "productName");
            Integer availability = (Integer) redisTemplate.opsForHash().get(cacheKey, "availability");
            String productUrl = (String) redisTemplate.opsForHash().get(cacheKey, "productUrl");
            Long price = toLong(redisTemplate.opsForHash().get(cacheKey, "price"));
            Long productId = toLong(redisTemplate.opsForHash().get(cacheKey, "productId"));

            // 캐시에서 조회 성공 로그
            log.info("캐시에서 판매처 상품 ID {} 데이터 조회 성공", productStoreId);

            // DTO 생성 및 반환
            return ProductResponseDto.builder()
                    .productStoreId(productStoreId)
                    .productId(productId)
                    .productName(productName)
                    .availability(availability)
                    .price(price)
                    .redirectUrl(productUrl)
                    .build();
        }

        return null;
    }

    // 모든 제품 조회 (캐시 우선)
    public List<ProductResponseDto> getAllProducts() {
        // DB에서 모든 제품 기본 정보 조회
        List<ProductStore> productStores = productStoreRepository.findAllWithProduct();
        List<ProductResponseDto> result = new ArrayList<>();

        for (ProductStore productStore : productStores) {
            // 캐시에서 제품 데이터 조회
            ProductResponseDto cachedProduct = getProductFromCache(productStore.getProductStoreId());

            if (cachedProduct != null) {
                // 캐시에서 조회된 데이터 사용
                result.add(cachedProduct);
            } else {
                // 캐시 미스: DB에서 조회한 데이터 사용
                log.info("캐시 미스: 판매처 상품 ID {} 데이터를 DB에서 조회", productStore.getProductStoreId());

                ProductResponseDto dto = ProductResponseDto.builder()
                        .productStoreId(productStore.getProductStoreId())
                        .productId(productStore.getProduct().getProductId())
                        .productName(productStore.getProduct().getProductName())
                        .availability(productStore.getAvailability())
                        .price(productStore.getCurrentPrice())
                        .lastUpdated(productStore.getLastUpdated())
                        .redirectUrl(productStore.getProductUrl())
                        .build();

                // DB에서 조회한 데이터를 Redis에 캐싱
                String cacheKey = createProductCacheKey(productStore.getProductStoreId());
                redisTemplate.opsForHash().put(cacheKey, "productId", dto.getProductId());
                redisTemplate.opsForHash().put(cacheKey, "productName", dto.getProductName());
                redisTemplate.opsForHash().put(cacheKey, "availability", dto.getAvailability());
                redisTemplate.opsForHash().put(cacheKey, "productUrl", dto.getRedirectUrl());
                if (dto.getPrice() != null) {
                    redisTemplate.opsForHash().put(cacheKey, "price", dto.getPrice());
                }
                // 캐시 만료 시간 설정 (1분)
                redisTemplate.expire(cacheKey, java.time.Duration.ofMinutes(1));

                log.info("판매처 상품 ID {} 데이터 캐싱 완료", productStore.getProductStoreId());

                result.add(dto);

            }
        }

        return result;
    }

    // 특정 키워드로 제품 필터링 (캐시 우선)
    public List<ProductResponseDto> getProductsByKeyword(String keyword) {
        List<ProductResponseDto> allProducts = getAllProducts();

        // 키워드로 필터링
        return allProducts.stream()
                .filter(product -> product.getProductName() != null &&
                        product.getProductName().toLowerCase().contains(keyword.toLowerCase()))
                .collect(Collectors.toList());
    }

    // Redis 직렬화 결과에 따라 Integer/Long 어느 쪽으로든 올 수 있음
    private static Long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }
}
