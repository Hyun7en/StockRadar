package org.example.stockradar.feature.product.service;

import org.example.stockradar.feature.product.dto.ProductHistoryDto;
import org.example.stockradar.feature.product.dto.ProductHistoryDto.PricePoint;
import org.example.stockradar.feature.product.dto.ProductHistoryDto.StockPoint;
import org.example.stockradar.feature.product.entity.PriceHistory;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.entity.StockHistory;
import org.example.stockradar.feature.product.repository.PriceHistoryRepository;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.repository.StockHistoryRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class ProductQueryServiceTest {

    private final ProductStoreRepository repository = mock(ProductStoreRepository.class);
    private final PriceHistoryRepository prices = mock(PriceHistoryRepository.class);
    private final StockHistoryRepository stocks = mock(StockHistoryRepository.class);
    private final ProductQueryService service = new ProductQueryService(repository, prices, stocks,
            new StockTimelineService(stocks, repository));

    private static ProductResponseDto dto(long id, String name, int availability, Long price) {
        return new ProductResponseDto(id, id, name, availability, price, LocalDateTime.now(), "https://x/" + id, "컴퓨존");
    }

    @Test
    void 그_모델만_골라_재고있는_상품부터_가격순으로_정렬한다() {
        given(repository.findDtosByProductNameContaining("5060")).willReturn(List.of(
                dto(1, "지포스 RTX 5060 A", 0, null),         // 품절
                dto(2, "지포스 RTX 5060 Ti B", 1, 600_000L),  // 다른 모델 (Ti)
                dto(3, "지포스 RTX 5060 C", 1, 720_000L),
                dto(4, "지포스 RTX 5060 D", 1, 690_000L)));

        List<ProductResponseDto> result = service.findByModel(TrackedModel.RTX_5060);

        assertThat(result).extracting(ProductResponseDto::getProductStoreId).containsExactly(4L, 3L, 1L);
    }

    @Test
    void 두_시간_넘게_확인되지_않은_상품은_재고가_있어도_뒤로_간다() {
        LocalDateTime now = LocalDateTime.now();
        given(repository.findDtosByProductNameContaining("5060")).willReturn(List.of(
                new ProductResponseDto(1L, 1L, "지포스 RTX 5060 A", 1, 500_000L, now.minusHours(3), "https://x/1", "컴퓨존"),
                new ProductResponseDto(2L, 2L, "지포스 RTX 5060 B", 1, 700_000L, now.minusHours(1), "https://x/2", "컴퓨존")));

        List<ProductResponseDto> result = service.findByModel(TrackedModel.RTX_5060);

        assertThat(result).extracting(ProductResponseDto::getProductStoreId).containsExactly(2L, 1L);
        assertThat(result).extracting(ProductResponseDto::isStale).containsExactly(false, true);
    }

    @Test
    void 기간_전의_마지막_값이_기간_시작_값이_된다() {
        LocalDateTime now = LocalDateTime.now();
        given(repository.findById(1L)).willReturn(Optional.of(ProductStore.builder().currentPrice(700_000L).availability(1).build()));
        given(prices.findByProductStore_ProductStoreIdOrderByRecordedAtAsc(1L)).willReturn(List.of(
                PriceHistory.builder().price(900_000L).recordedAt(now.minusDays(200)).build(),
                PriceHistory.builder().price(800_000L).recordedAt(now.minusDays(40)).build(),
                PriceHistory.builder().price(700_000L).recordedAt(now.minusDays(5)).build()));
        given(stocks.findByProductStore_ProductStoreIdOrderByRecordedAtAsc(1L)).willReturn(List.of(
                StockHistory.builder().availability(0).recordedAt(now.minusDays(60)).build(),
                StockHistory.builder().availability(1).recordedAt(now.minusDays(5)).build()));

        ProductHistoryDto result = service.findHistory(1L, 30);

        assertThat(result.prices()).containsExactly(
                new PricePoint(result.from(), 800_000L), new PricePoint(now.minusDays(5), 700_000L));
        assertThat(result.stocks()).containsExactly(
                new StockPoint(result.from(), false), new StockPoint(now.minusDays(5), true));
    }

    @Test
    void 추적을_시작한_지_기간보다_짧으면_첫_기록부터_준다() {
        LocalDateTime first = LocalDateTime.now().minusDays(3);
        given(repository.findById(1L)).willReturn(Optional.of(ProductStore.builder().currentPrice(700_000L).availability(1).build()));
        given(prices.findByProductStore_ProductStoreIdOrderByRecordedAtAsc(1L)).willReturn(List.of(
                PriceHistory.builder().price(700_000L).recordedAt(first).build()));

        assertThat(service.findHistory(1L, 30).prices()).containsExactly(new PricePoint(first, 700_000L));
    }

    @Test
    void 이력이_없으면_현재_값이_이어지고_가격도_모르면_가격은_비어_있다() {
        given(repository.findById(1L)).willReturn(Optional.of(ProductStore.builder().currentPrice(700_000L).availability(1).build()));
        given(repository.findById(2L)).willReturn(Optional.of(ProductStore.builder().availability(0).build()));

        ProductHistoryDto priced = service.findHistory(1L, 365);
        assertThat(priced.prices()).containsExactly(new PricePoint(priced.from(), 700_000L));
        ProductHistoryDto unpriced = service.findHistory(2L, 365);
        assertThat(unpriced.prices()).isEmpty();
        assertThat(unpriced.stocks()).containsExactly(new StockPoint(unpriced.from(), false));
    }

    @Test
    void 없는_판매처_상품의_이력은_404() {
        assertThatThrownBy(() -> service.findHistory(99L, 30))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_NOT_FOUND));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 366})
    void 기간이_범위를_벗어나면_400(int days) {
        assertThatThrownBy(() -> service.findHistory(1L, days))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }
}
