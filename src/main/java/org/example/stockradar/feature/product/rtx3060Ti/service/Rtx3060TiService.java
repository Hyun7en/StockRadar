package org.example.stockradar.feature.product.rtx3060Ti.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.crawl.entity.ProductStore;
import org.example.stockradar.feature.crawl.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor

public class Rtx3060TiService {

    private final ProductStoreRepository productStoreRepository;
    //시나리오2
    public List<ProductResponseDto> getRtx3060TiInfo() {
        try {
            // 데이터베이스에서 직접 RTX 3060Ti 제품 필터링
            List<ProductStore> products = productStoreRepository.findByProductNameKeywords(
                    "rtx 3060ti",
                    "rtx 3060 ti",
                    "rtx3060ti",
                    "3060ti",
                    "3060 ti");

            if (products.isEmpty()) {
                throw new BusinessException(ErrorCode.STOCK_INFO_NOT_FOUND);
            }

            log.info("총 {} 개의 RTX 3060Ti 제품 정보를 조회했습니다.", products.size());

            // Product 엔티티를 ProductResponseDto로 변환
            return products.stream()
                    .map(productStore -> ProductResponseDto.builder()
                            .productStoreId(productStore.getProductStoreId())
                            .productId(productStore.getProduct().getProductId())
                            .productName(productStore.getProduct().getProductName())
                            .availability(productStore.getAvailability())
                            .price(productStore.getCurrentPrice())
                            .lastUpdated(productStore.getLastUpdated())
                            .productUrl(productStore.getProductUrl())
                            .build())
                    .collect(Collectors.toList());

        } catch (Exception e) {
            log.error("RTX 3060Ti 제품 정보 조회 중 오류 발생: {}", e.getMessage(), e);
            return Collections.emptyList(); // null 대신 빈 리스트 반환
        }
    }
}
