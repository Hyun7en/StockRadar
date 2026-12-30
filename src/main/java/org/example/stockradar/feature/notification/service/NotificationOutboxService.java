package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.entity.NotificationOutbox;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.feature.notification.repository.NotificationOutboxRepository;
import org.example.stockradar.feature.product.StockChangedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 보낼 알림을 notification_outbox에 적는다. 발행은 NotificationOutboxPublisher가 한다 (ADR 0032).
 * 재고 상태나 목표가 알린 시각을 바꾸는 트랜잭션 안에서만 부른다. 둘 중 하나만 저장되는 일이 없게 한다
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(propagation = Propagation.MANDATORY)
public class NotificationOutboxService {

    private final NotificationOutboxRepository outboxRepository;
    private final InterestProductRepository interestProductRepository;

    @EventListener
    public void onStockChanged(StockChangedEvent change) {
        List<InterestProduct> interests = interestProductRepository.findForUpdateByProductStoreId(change.productStoreId());
        if (interests.isEmpty()) {
            log.info("판매처 상품 ID {} 에 대해 관심 상품 등록된 사용자가 없습니다.", change.productStoreId());
            return;
        }
        save(NotificationType.STOCK_CHANGE, interests, change.availability());
        // 목표가 이하로 다시 들어왔으면 이 알림 하나로 알린다. 표시해 두지 않으면 바로 뒤의 TargetPriceService가 하나 더 적는다 (#324)
        interests.stream().filter(InterestProduct::isBuyableAtTarget).forEach(InterestProduct::markTargetNotified);
    }

    public void saveRegistration(InterestProduct interest) {
        save(NotificationType.REGISTRATION, List.of(interest), null);
    }

    public void saveTargetPrice(InterestProduct interest) {
        save(NotificationType.TARGET_PRICE, List.of(interest), null);
    }

    /** 아직 발행하지 않은 같은 종류의 알림은 새 알림으로 바꾼다. 재고가 여러 번 바뀌어도 마지막 것만 나간다 */
    private void save(NotificationType type, List<InterestProduct> interests, Integer availability) {
        // 없는 줄을 DELETE하면 그 사이가 잠겨 다른 상품의 저장과 데드락이 날 수 있으므로 있을 때만 지운다
        List<Long> old = outboxRepository.findIds(type, interests.stream().map(InterestProduct::getId).toList());
        if (!old.isEmpty()) {
            outboxRepository.deleteByIds(old);
        }
        outboxRepository.saveAll(interests.stream().map(interest -> NotificationOutbox.builder()
                .eventId(UUID.randomUUID().toString()).interestProduct(interest).type(type).availability(availability)
                .createdAt(LocalDateTime.now()).build()).toList());
    }
}
