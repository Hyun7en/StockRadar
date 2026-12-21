package org.example.stockradar.feature.crawl.consumer;

import org.example.stockradar.feature.crawl.dto.CrawlResultMessage;
import org.example.stockradar.feature.crawl.service.CrawlIngestService;
import org.example.stockradar.feature.notification.service.TargetPriceService;
import org.example.stockradar.feature.product.service.StockChangeService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CrawlResultConsumerTest {

    private final CrawlIngestService service = mock(CrawlIngestService.class);
    private final StockChangeService stockChangeService = mock(StockChangeService.class);
    private final TargetPriceService targetPriceService = mock(TargetPriceService.class);
    private final CrawlResultConsumer consumer = new CrawlResultConsumer(JsonMapper.builder().build(), service, stockChangeService, targetPriceService);

    @Test
    void 크롤러가_보낸_JSON을_읽어_저장한다_품절이면_가격은_null() {
        consumer.listen("""
                {"store":"컴퓨존","category":"GraphicsCard","productName":"[MSI] 지포스 RTX 5060 벤투스",
                 "productUrl":"https://www.compuzone.co.kr/product/product_detail.htm?ProductNo=1242692",
                 "inStock":false,"price":null,"crawledAt":"2026-11-30T14:40:08Z","extra":"무시"}
                """);

        ArgumentCaptor<CrawlResultMessage> captor = ArgumentCaptor.forClass(CrawlResultMessage.class);
        verify(service).ingest(captor.capture());
        assertThat(captor.getValue().inStock()).isFalse();
        assertThat(captor.getValue().price()).isNull();
        assertThat(captor.getValue().productName()).isEqualTo("[MSI] 지포스 RTX 5060 벤투스");
        assertThat(captor.getValue().crawledAt()).isEqualTo(Instant.parse("2026-11-30T14:40:08Z"));
    }

    @Test
    void 형식이_잘못된_메시지는_저장하지_않고_넘긴다() {
        consumer.listen("{not json");

        verify(service, never()).ingest(any());
    }

    @Test
    void 수집_시각이_없거나_잘못되면_저장하지_않는다() {
        consumer.listen(VALID.replace(",\"crawledAt\":\"2026-11-30T14:40:08Z\"", ""));
        consumer.listen(VALID.replace("2026-11-30T14:40:08Z", "어제"));

        verify(service, never()).ingest(any());
    }

    @Test
    void 필수_값이_없으면_저장하지_않는다() {
        consumer.listen("{\"store\":\"컴퓨존\",\"category\":\"GraphicsCard\",\"productName\":\"x\",\"inStock\":true,\"price\":1}");

        verify(service, never()).ingest(any());
    }

    private static final String VALID = "{\"store\":\"컴퓨존\",\"category\":\"GraphicsCard\",\"productName\":\"x\",\"productUrl\":\"https://x\",\"inStock\":true,\"price\":1,\"crawledAt\":\"2026-11-30T14:40:08Z\"}";

    @Test
    void 저장한_상품의_재고_변화를_바로_확인한다() {
        when(service.ingest(any())).thenReturn(7L);

        consumer.listen(VALID);

        verify(stockChangeService).checkAndNotify(7L);
        verify(targetPriceService).checkAndNotify(7L);
    }

    @Test
    void 알림이_실패해도_저장한_메시지를_다시_처리하지_않는다() {
        when(service.ingest(any())).thenReturn(7L);
        when(stockChangeService.checkAndNotify(7L)).thenThrow(new IllegalStateException("broker down"));

        assertThatCode(() -> consumer.listen(VALID)).doesNotThrowAnyException();
        verify(targetPriceService).checkAndNotify(7L);  // 재고 알림이 실패해도 목표가는 확인한다
    }
}
