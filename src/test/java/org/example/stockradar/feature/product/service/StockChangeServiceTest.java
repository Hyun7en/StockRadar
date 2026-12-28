package org.example.stockradar.feature.product.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.feature.notification.service.NotificationService;
import org.apache.kafka.common.KafkaException;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

class StockChangeServiceTest {

    private final ProductStoreRepository productStoreRepository = mock(ProductStoreRepository.class);
    private final InterestProductRepository interestProductRepository = mock(InterestProductRepository.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final StockChangeService service =
            new StockChangeService(productStoreRepository, interestProductRepository, notificationService);

    private ProductStore productStore(Integer lastNotified, int availability) {
        ProductStore ps = new ProductStore();
        ps.setProductStoreId(7L);
        ps.setProduct(Product.builder().productName("RTX 5070").modelName("RTX 5070").build());
        ps.setProductUrl("https://x/7");
        ps.setAvailability(availability);
        ps.setLastNotifiedAvailability(lastNotified);
        ps.setLastUpdated(LocalDateTime.now());
        given(productStoreRepository.findByIdForUpdate(7L)).willReturn(Optional.of(ps));
        return ps;
    }

    @Test
    void 처음_보는_상품은_알림_없이_현재_재고만_기억한다() {
        ProductStore ps = productStore(null, 1);

        assertThat(service.checkAndNotify(7L)).isFalse();

        assertThat(ps.getLastNotifiedAvailability()).isEqualTo(1);
        verifyNoInteractions(notificationService);
    }

    @Test
    void 재고가_그대로면_아무것도_하지_않는다() {
        ProductStore ps = productStore(1, 1);

        assertThat(service.checkAndNotify(7L)).isFalse();

        verifyNoInteractions(notificationService, interestProductRepository);
    }

    @Test
    void 재고가_바뀌면_관심_등록한_회원마다_알리고_상태를_갱신한다() {
        ProductStore ps = productStore(0, 1);
        InterestProduct a = mock(InterestProduct.class);
        InterestProduct b = mock(InterestProduct.class);
        given(a.getMember()).willReturn(new Member("a@test.com", "pw", "A", null, Role.MEMBER));
        given(b.getMember()).willReturn(new Member("b@test.com", "pw", "B", null, Role.MEMBER));
        given(a.getId()).willReturn(1L);
        given(b.getId()).willReturn(2L);
        given(interestProductRepository.findWithMemberByProductStoreId(7L)).willReturn(List.of(a, b));

        assertThat(service.checkAndNotify(7L)).isTrue();

        verify(notificationService).sendNotificationEvent(eq("a@test.com"), eq(1L), anyString(), eq("재고 있음"),
                eq(NotificationType.STOCK_CHANGE), eq("RTX 5070"), eq("https://x/7"), eq(7L));
        verify(notificationService).sendNotificationEvent(eq("b@test.com"), eq(2L), anyString(), eq("재고 있음"),
                eq(NotificationType.STOCK_CHANGE), eq("RTX 5070"), eq("https://x/7"), eq(7L));
        assertThat(ps.getLastNotifiedAvailability()).isEqualTo(1);
        assertThat(ps.getLastNotifiedAt()).isNotNull();
    }

    @Test
    void 오래된_수집_결과는_알리지_않고_새로_수집되면_알린다() {
        // 앱이 꺼진 동안 쌓인 결과를 뒤늦게 처리하는 경우 (#177)
        ProductStore ps = productStore(0, 1);
        InterestProduct a = mock(InterestProduct.class);
        given(a.getMember()).willReturn(new Member("a@test.com", "pw", "A", null, Role.MEMBER));
        given(interestProductRepository.findWithMemberByProductStoreId(7L)).willReturn(List.of(a));
        ps.setLastUpdated(LocalDateTime.now().minusMinutes(11));

        assertThat(service.checkAndNotify(7L)).isFalse();
        verifyNoInteractions(notificationService);
        assertThat(ps.getLastNotifiedAvailability()).isZero();

        ps.setLastUpdated(LocalDateTime.now());
        assertThat(service.checkAndNotify(7L)).isTrue();
    }

    @Test
    void 알림_발행이_실패하면_상태를_갱신하지_않아_다음_주기에_다시_시도한다() {
        ProductStore ps = productStore(0, 1);
        InterestProduct a = mock(InterestProduct.class);
        given(a.getMember()).willReturn(new Member("a@test.com", "pw", "A", null, Role.MEMBER));
        given(a.getId()).willReturn(1L);
        given(interestProductRepository.findWithMemberByProductStoreId(7L)).willReturn(List.of(a));
        willThrow(new CompletionException(new KafkaException("broker down")))
                .given(notificationService).sendNotificationEvent(any(), any(), any(), any(), any(), any(), any(), any());

        assertThatThrownBy(() -> service.checkAndNotify(7L)).isInstanceOf(CompletionException.class);

        assertThat(ps.getLastNotifiedAvailability()).isZero();
        assertThat(ps.getLastNotifiedAt()).isNull();
    }
}
