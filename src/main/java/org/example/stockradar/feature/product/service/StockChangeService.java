package org.example.stockradar.feature.product.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.product.StockFreshness;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.feature.notification.service.NotificationService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 판매처 상품의 재고 변화(마지막으로 알린 재고 상태 last_notified_availability와 현재 재고 비교)를 감지해
 * 관심 등록한 회원에게 알림 이벤트를 보낸다.
 * 수집 결과를 저장한 직후(CrawlResultConsumer) 부르고, 발행에 실패한 상품은 StockChangeScheduler가 다시 부른다 (ADR 0015).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class StockChangeService {

    private final ProductStoreRepository productStoreRepository;
    private final InterestProductRepository interestProductRepository;
    private final NotificationService notificationService;

    /**
     * 주어진 제품의 DB에 저장된 마지막 알림 전송 상태와 현재 재고 상태를 비교하여,
     * 변경된 경우 알림 이벤트를 생성 및 전송하고, DB의 lastNotifiedAvailability를 업데이트합니다.
     * 행을 잠그고 확인하므로 동시에 불려도 한 번만 알린다. 발행이 실패하면 예외와 함께 되돌려져 다음 주기에 다시 시도한다.
     * @param productStoreId 대상 판매처 상품 ID
     * @return 재고 상태가 바뀌어 알림 처리를 했으면 true (관심 등록한 회원이 없어도 true)
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean checkAndNotify(Long productStoreId) {
        ProductStore productStore = productStoreRepository.findByIdForUpdate(productStoreId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        // DB에 저장된 마지막 알림 전송 시의 재고 상태
        Integer oldAvailability = productStore.getLastNotifiedAvailability();
        // DB의 현재 재고 상태 (예: 0: 재고 없음, 1: 재고 있음)
        Integer newAvailability = productStore.getAvailability();

        // 최초 알림 전송 전(초기 로딩)인 경우, 알림 전송 없이 상태만 업데이트
        if (oldAvailability == null) {
            productStore.setLastNotifiedAvailability(newAvailability);
            log.info("판매처 상품 ID {} 최초 알림 상태 설정: {}", productStoreId, newAvailability);
            return false;
        }
        // 이전 알림 상태와 현재 상태가 다르면 알림 전송. 오래된 수집 결과면 상태도 그대로 두어 다음 수집 때 다시 비교한다 (ADR 0018)
        else if (!oldAvailability.equals(newAvailability) && StockFreshness.isRecentEnoughToNotify(productStore.getLastUpdated())) {
            String oldStatus = (oldAvailability == 1) ? "재고 있음" : "재고 없음";
            String newStatus = (newAvailability == 1) ? "재고 있음" : "재고 없음";
            log.info("판매처 상품 ID {} 재고 상태 변경 감지: {} -> {}", productStoreId, oldStatus, newStatus);

            // 해당 판매처 상품에 관심을 등록한 모든 사용자에게 unified 알림 전송 처리
            List<InterestProduct> interestProducts = interestProductRepository.findWithMemberByProductStoreId(productStoreId);
            if (!interestProducts.isEmpty()) {
                for (InterestProduct interestProduct : interestProducts) {
                    // 각 관심 상품 등록 정보에서 회원의 식별정보(이메일)를 가져옴
                    String memberId = interestProduct.getMember().getMemberId();
                    Long interestProductId = interestProduct.getId();
                    // messageContent는 내부에서 채널별로 생성되므로 빈 문자열로 전달합니다.
                    notificationService.sendNotificationEvent(
                            memberId,
                            interestProductId,
                            "",           // messageContent: 내부에서 생성하도록 빈 값 전달
                            newStatus,    // 재고 상태를 텍스트("재고 있음"/"재고 없음")로 전달
                            NotificationType.STOCK_CHANGE,
                            productStore.getProduct().getProductName(),
                            productStore.getProductUrl(),
                            productStoreId
                    );
                }
            } else {
                log.info("판매처 상품 ID {} 에 대해 관심 상품 등록된 사용자가 없습니다.", productStoreId);
            }

            // 마지막 알림 전송 상태 업데이트
            productStore.setLastNotifiedAvailability(newAvailability);
            productStore.setLastNotifiedAt(LocalDateTime.now());
            return true;
        }
        return false;
    }
}
