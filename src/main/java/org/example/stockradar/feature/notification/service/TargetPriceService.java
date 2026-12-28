package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.feature.product.StockFreshness;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관심상품이 목표가 이하가 되면 알린다 (#162). 수집 결과를 저장한 직후마다 부른다.
 * 목표가 이하인 동안에는 한 번만 알리고, 목표가보다 오르면 다음에 내려올 때 다시 알린다.
 * 발행이 실패하면 알린 시각이 되돌려져 다음 수집 때 다시 시도한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TargetPriceService {

    private final ProductStoreRepository productStoreRepository;
    private final InterestProductRepository interestProductRepository;
    private final NotificationService notificationService;

    @Transactional(rollbackFor = Exception.class)
    public void checkAndNotify(Long productStoreId) {
        ProductStore productStore = productStoreRepository.findWithProductById(productStoreId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        Long price = productStore.getCurrentPrice();
        // 품절이면 살 수 없고 가격도 마지막에 본 값이라 판단하지 않는다
        if (productStore.getAvailability() != 1 || price == null) {
            return;
        }
        // 오래된 수집 결과의 가격은 이미 바뀌었을 수 있다. 다음 수집 때 확인한다 (ADR 0018)
        if (!StockFreshness.isRecentEnoughToNotify(productStore.getLastUpdated())) {
            return;
        }
        for (InterestProduct interestProduct : interestProductRepository.findWithTargetPriceForUpdate(productStoreId)) {
            Long targetPrice = interestProduct.getTargetPrice();
            if (price > targetPrice) {
                interestProduct.clearTargetNotified();
            } else if (interestProduct.getTargetNotifiedAt() == null) {
                notificationService.sendNotificationEvent(
                        interestProduct.getMember().getMemberId(),
                        interestProduct.getId(),
                        "",
                        String.format("%,d원 (목표가 %,d원)", price, targetPrice),
                        NotificationType.TARGET_PRICE,
                        productStore.getProduct().getProductName(),
                        productStore.getProductUrl(),
                        productStoreId);
                interestProduct.markTargetNotified();
                log.info("목표가 알림: 판매처 상품 ID {}, 관심상품 ID {}", productStoreId, interestProduct.getId());
            }
        }
    }
}
