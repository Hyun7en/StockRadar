package org.example.stockradar.feature.crawl.consumer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.crawl.dto.CrawlResultMessage;
import org.example.stockradar.feature.crawl.service.CrawlIngestService;
import org.example.stockradar.feature.notification.service.TargetPriceService;
import org.example.stockradar.feature.product.service.StockChangeService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * 크롤러 수집 결과(crawl-results)를 받아 저장하고, 재고가 바뀌었거나(ADR 0015) 목표가 이하가 되면(#162) 바로 알린다.
 * 크롤러(Python)는 Java 타입을 모르므로 문자열로 받아 직접 JSON을 읽는다.
 * 형식이 잘못된 메시지는 재시도해도 소용없으므로 로그만 남기고 넘긴다.
 * 저장 중 예외는 다시 던져 컨테이너의 재시도(KafkaConsumerConfig.crawlResultListenerContainerFactory)에 맡긴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CrawlResultConsumer {

    public static final String TOPIC = "crawl-results";

    private final ObjectMapper objectMapper;
    private final CrawlIngestService crawlIngestService;
    private final StockChangeService stockChangeService;
    private final TargetPriceService targetPriceService;

    @KafkaListener(topics = TOPIC, groupId = "crawl-ingest", containerFactory = "crawlResultListenerContainerFactory")
    public void listen(String payload) {
        CrawlResultMessage message;
        try {
            message = objectMapper.readValue(payload, CrawlResultMessage.class);
        } catch (JacksonException e) {
            log.error("crawl-results 메시지 형식 오류, 건너뜀: {}", e.getOriginalMessage());
            return;
        }
        if (!message.isValid()) {
            log.error("crawl-results 필수 값 누락, 건너뜀: store={}, url={}", message.store(), message.productUrl());
            return;
        }
        Long productStoreId = crawlIngestService.ingest(message);
        try {
            stockChangeService.checkAndNotify(productStoreId);
        } catch (Exception e) {
            // 저장은 이미 끝났으므로 메시지를 다시 처리하지 않는다. 알림은 StockChangeScheduler가 다시 시도한다
            log.error("판매처 상품 ID {} 재고 변화 알림 실패, 다음 주기에 다시 시도", productStoreId, e);
        }
        try {
            targetPriceService.checkAndNotify(productStoreId);
        } catch (Exception e) {
            log.error("판매처 상품 ID {} 목표가 알림 실패, 다음 수집 때 다시 시도", productStoreId, e);
        }
    }
}
