package org.example.stockradar.feature.product.service;

import org.example.stockradar.feature.product.StockChangedEvent;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

class StockChangeServiceTest {

    private final ProductStoreRepository productStoreRepository = mock(ProductStoreRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final StockChangeService service = new StockChangeService(productStoreRepository, events);

    private ProductStore productStore(Integer lastNotified, int availability) {
        ProductStore ps = ProductStore.builder().productStoreId(7L)
                .product(Product.builder().productName("RTX 5070").modelName("RTX 5070").build()).productUrl("https://x/7")
                .availability(availability).lastNotifiedAvailability(lastNotified).lastUpdated(LocalDateTime.now()).build();
        given(productStoreRepository.findByIdForUpdate(7L)).willReturn(Optional.of(ps));
        return ps;
    }

    @Test
    void 처음_보는_제품은_알림_없이_현재_재고만_기억한다() {
        ProductStore ps = productStore(null, 1);

        assertThat(service.checkAndNotify(7L)).isFalse();

        assertThat(ps.getLastNotifiedAvailability()).isEqualTo(1);
        verifyNoInteractions(events);
    }

    @Test
    void 재고가_그대로면_아무것도_하지_않는다() {
        ProductStore ps = productStore(1, 1);

        assertThat(service.checkAndNotify(7L)).isFalse();

        verifyNoInteractions(events);
    }

    @Test
    void 재고가_바뀌면_바뀐_사실을_알리고_상태를_갱신한다() {
        ProductStore ps = productStore(0, 1);

        assertThat(service.checkAndNotify(7L)).isTrue();

        verify(events).publishEvent(new StockChangedEvent(7L, 1));
        assertThat(ps.getLastNotifiedAvailability()).isEqualTo(1);
        assertThat(ps.getLastNotifiedAt()).isNotNull();
    }

    @Test
    void 오래된_수집_결과는_알리지_않고_새로_수집되면_알린다() {
        // 앱이 꺼진 동안 쌓인 결과를 뒤늦게 처리하는 경우 (#177)
        ProductStore ps = productStore(0, 1);
        ps.applyCrawl(ps.getProduct(), ps.getStore(), 1, null, LocalDateTime.now().minusMinutes(11));

        assertThat(service.checkAndNotify(7L)).isFalse();
        verifyNoInteractions(events);
        assertThat(ps.getLastNotifiedAvailability()).isZero();

        ps.applyCrawl(ps.getProduct(), ps.getStore(), 1, null, LocalDateTime.now());
        assertThat(service.checkAndNotify(7L)).isTrue();
    }

    @Test
    void 알림_처리가_실패하면_상태를_갱신하지_않아_다음_주기에_다시_시도한다() {
        ProductStore ps = productStore(0, 1);
        willThrow(new IllegalStateException("db down")).given(events).publishEvent(any(Object.class));

        assertThatThrownBy(() -> service.checkAndNotify(7L)).isInstanceOf(IllegalStateException.class);

        assertThat(ps.getLastNotifiedAvailability()).isZero();
        assertThat(ps.getLastNotifiedAt()).isNull();
    }
}
