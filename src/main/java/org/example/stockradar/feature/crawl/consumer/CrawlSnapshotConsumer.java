package org.example.stockradar.feature.crawl.consumer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.crawl.dto.CrawlSnapshotMessage;
import org.example.stockradar.feature.crawl.service.CrawlSnapshotService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** 크롤러가 보낸 모델별 상품 목록(crawl-snapshots)을 받아 사라진 상품을 센다. 오류 처리는 CrawlResultConsumer와 같다 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CrawlSnapshotConsumer {

    public static final String TOPIC = "crawl-snapshots";

    private final ObjectMapper objectMapper;
    private final CrawlSnapshotService crawlSnapshotService;

    @KafkaListener(topics = TOPIC, groupId = "crawl-snapshot", containerFactory = "crawlResultListenerContainerFactory")
    public void listen(String payload) {
        CrawlSnapshotMessage message;
        try {
            message = objectMapper.readValue(payload, CrawlSnapshotMessage.class);
        } catch (JacksonException e) {
            log.error("crawl-snapshots 메시지 형식 오류, 건너뜀: {}", e.getOriginalMessage());
            return;
        }
        if (!message.isValid()) {
            log.error("crawl-snapshots 필수 값 누락, 건너뜀: store={}, model={}", message.store(), message.model());
            return;
        }
        crawlSnapshotService.countMissing(message);
    }
}
