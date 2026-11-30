package org.example.stockradar.feature.crawl.consumer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.crawl.dto.CrawlResultMessage;
import org.example.stockradar.feature.crawl.service.CrawlIngestService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * 크롤러 수집 결과(crawl-results)를 받아 저장한다.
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

    @KafkaListener(topics = TOPIC, groupId = "crawl-ingest", containerFactory = "crawlResultListenerContainerFactory")
    public void listen(String payload) {
        CrawlResultMessage message;
        try {
            message = objectMapper.readValue(payload, CrawlResultMessage.class);
        } catch (JsonProcessingException e) {
            log.error("crawl-results 메시지 형식 오류, 건너뜀: {}", e.getOriginalMessage());
            return;
        }
        if (!message.isValid()) {
            log.error("crawl-results 필수 값 누락, 건너뜀: store={}, url={}", message.store(), message.productUrl());
            return;
        }
        crawlIngestService.ingest(message);
    }
}
