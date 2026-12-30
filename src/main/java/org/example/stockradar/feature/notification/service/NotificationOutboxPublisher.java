package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationOutbox;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.NotificationOutboxRepository;
import org.example.stockradar.feature.product.StockFreshness;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * notification_outbox의 알림을 하나씩 Kafka에 발행하고 지운다 (ADR 0032).
 * Kafka를 기다리는 동안 DB 트랜잭션을 열지 않는다. 발행하고 지우기 전에 꺼지거나 채널 일부만 발행되면 같은 번호로 다시 발행하고,
 * 이미 나간 채널은 NotificationDeliveryService가 거른다 (ADR 0031)
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationOutboxPublisher {

    /** Kafka가 멈췄으면 하나마다 오래 기다리므로 이만큼 연속으로 실패하면 다음 회차에 다시 한다 */
    private static final int MAX_FAILURES_IN_A_ROW = 2;

    private final NotificationOutboxRepository outboxRepository;
    private final NotificationSettingService notificationSettingService;
    private final KafkaNotificationProducer kafkaNotificationProducer;

    @Scheduled(fixedDelay = 5_000)
    public void publish() {
        Long lastId = 0L;
        int failures = 0;
        while (failures < MAX_FAILURES_IN_A_ROW) {
            // 하나씩 읽는다. 앞의 발행이 오래 걸렸어도 그때의 재고와 가격으로 다시 판단한다
            NotificationOutbox next = outboxRepository
                    .findNextSendable(lastId, StockFreshness.notifiableSince(), Limit.of(1)).orElse(null);
            if (next == null) {
                return;
            }
            lastId = next.getNotificationOutboxId();
            NotificationEvent event;
            try {
                event = toEvent(next);
            } catch (RuntimeException e) {
                // Kafka 문제가 아니므로 실패로 세지 않는다. 세면 이런 줄이 앞에 있을 때 뒤의 알림이 모두 막힌다
                log.error("알림 내용을 만들지 못해 건너뜀: outboxId={}, type={}", lastId, next.getType(), e);
                continue;
            }
            try {
                kafkaNotificationProducer.sendNotification(event);
                failures = 0;
            } catch (RuntimeException e) {
                failures++;
                log.error("알림 발행 실패, 다음 회차에 다시 시도: outboxId={}, eventId={}", lastId, event.getEventId(), e);
                continue;
            }
            outboxRepository.deleteByIds(List.of(lastId));
            log.info("알림 발행: eventId={}, type={}, channels={}", event.getEventId(), event.getNotificationType(), event.getChannels());
        }
    }

    private NotificationEvent toEvent(NotificationOutbox outbox) {
        InterestProduct interest = outbox.getInterestProduct();
        ProductStore productStore = interest.getProductStore();
        String memberId = interest.getMember().getMemberId();
        NotificationType type = typeToSend(outbox);
        return NotificationEvent.builder()
                .eventId(outbox.getEventId())
                .interestProductId(interest.getId())
                .productStoreId(productStore.getProductStoreId())
                .memberId(memberId)       // 연락처는 consumer에서 memberId로 조회
                .messageContent("")
                .channels(channels(type, memberId))
                .notificationType(type)
                .productName(productStore.getProduct().getProductName())
                .productUrl(productStore.getProductUrl())
                .stockStatus(switch (type) {
                    case REGISTRATION -> "";
                    case STOCK_CHANGE -> outbox.getAvailability() == 1 ? "재고 있음" : "재고 없음";
                    case TARGET_PRICE, RESTOCK_AT_TARGET -> String.format("%,d원 (목표가 %,d원)", productStore.getCurrentPrice(), interest.getTargetPrice());
                })
                .build();
    }

    /** 목표가 이하로 다시 들어온 상품은 재고와 목표가를 한 번에 알린다. 저장할 때가 아니라 지금 가격으로 정한다 (#324) */
    private NotificationType typeToSend(NotificationOutbox outbox) {
        return outbox.getType() == NotificationType.STOCK_CHANGE && outbox.getAvailability() == 1 && outbox.getInterestProduct().isBuyableAtTarget()
                ? NotificationType.RESTOCK_AT_TARGET : outbox.getType();
    }

    /** 지금 켜 둔 채널. 등록 확인은 문자 비용 때문에 이메일로만 보내고, 이메일을 껐으면 보내지 않는다 (#175) */
    private List<NotificationChannel> channels(NotificationType type, String memberId) {
        List<NotificationChannel> active = notificationSettingService.getActiveChannels(memberId);
        return type == NotificationType.REGISTRATION
                ? active.stream().filter(channel -> channel == NotificationChannel.EMAIL).toList() : active;
    }
}
