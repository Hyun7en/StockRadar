package org.example.stockradar.feature.crawl.consumer;

import org.example.stockradar.feature.crawl.dto.CrawlSnapshotMessage;
import org.example.stockradar.feature.crawl.service.CrawlSnapshotService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.mockito.Mockito.*;

class CrawlSnapshotConsumerTest {

    private final CrawlSnapshotService service = mock(CrawlSnapshotService.class);
    private final CrawlSnapshotConsumer consumer = new CrawlSnapshotConsumer(JsonMapper.builder().build(), service);

    @Test
    void 크롤러가_보낸_목록을_읽는다() {
        consumer.listen("{\"store\":\"컴퓨존\",\"model\":\"RTX 5060 Ti\",\"productUrls\":[\"https://a\",\"https://b\"]}");

        verify(service).countMissing(new CrawlSnapshotMessage("컴퓨존", "RTX 5060 Ti", List.of("https://a", "https://b")));
    }

    @Test
    void 형식이_잘못됐거나_빈_목록이면_넘긴다() {
        consumer.listen("{not json");
        consumer.listen("{\"store\":\"컴퓨존\",\"model\":\"RTX 5060 Ti\",\"productUrls\":[]}");

        verifyNoInteractions(service);
    }
}
