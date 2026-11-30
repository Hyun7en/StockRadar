package org.example.stockradar.feature.product.rtx4060Ti.service;

import org.example.stockradar.feature.crawl.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.dto.ProductCacheDto;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class Rtx4060TiAllCacheServiceV3CompletableFutureTest {

    @SuppressWarnings("unchecked")
    private final RedisTemplate<String, Object> redisTemplate = mock(RedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, Object> valueOps = mock(ValueOperations.class);
    private final ProductStoreRepository productStoreRepository = mock(ProductStoreRepository.class);
    private final Rtx4060TiAllCacheServiceV3CompletableFuture service =
            new Rtx4060TiAllCacheServiceV3CompletableFuture(productStoreRepository, redisTemplate);

    @Test
    void 재고_캐시만_있고_정적_캐시가_없으면_DB_값으로_응답한다() {
        // 서버 시작 후 크롤러가 새 상품을 넣은 상황: 1분 주기 재고 캐시만 있고, 주 1회 정적 캐시는 없음
        given(redisTemplate.opsForValue()).willReturn(valueOps);
        given(valueOps.get("product-store:static:1")).willReturn(null);
        given(valueOps.get("product-store:stock:1")).willReturn(
                ProductCacheDto.builder().productStoreId(1L).availability(1).price(569_000L).lastUpdated(LocalDateTime.now()).build());
        given(productStoreRepository.findDtosByProductNameKeywords(anyString(), anyString(), anyString(), anyString(), anyString()))
                .willReturn(List.of(new ProductResponseDto(1L, 10L, "갤럭시 RTX 4060 Ti", 1, 569_000L, LocalDateTime.now(), "https://a.example/1")));

        List<ProductResponseDto> result = service.getRtx4060TiInfo();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getProductName()).isEqualTo("갤럭시 RTX 4060 Ti");
        assertThat(result.get(0).getProductId()).isEqualTo(10L);
        assertThat(result.get(0).getProductUrl()).isEqualTo("https://a.example/1");
    }
}
