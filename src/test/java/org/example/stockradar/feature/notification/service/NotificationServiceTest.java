package org.example.stockradar.feature.notification.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.dto.InterestProductRequestDto;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

class NotificationServiceTest {

    private final NotificationSettingService settings = mock(NotificationSettingService.class);
    private final MemberRepository members = mock(MemberRepository.class);
    private final ProductStoreRepository productStores = mock(ProductStoreRepository.class);
    private final KafkaNotificationProducer producer = mock(KafkaNotificationProducer.class);
    private final NotificationService service = new NotificationService(settings, members, productStores, producer);

    private final InterestProductRequestDto request = new InterestProductRequestDto();

    @BeforeEach
    void setUp() {
        request.setProductStoreId(1L);
        given(members.findByMemberId("me@test.com")).willReturn(new Member("me@test.com", "pw", "나", null, Role.MEMBER));
        given(productStores.findWithProductById(1L)).willReturn(Optional.of(ProductStore.builder()
                .productStoreId(1L).productUrl("https://store.test/1").product(Product.builder().productName("RTX 5070").build()).build()));
    }

    @Test
    void 관심상품을_등록하면_문자를_켰어도_메일로만_확인을_보낸다() {
        given(settings.getActiveChannels("me@test.com")).willReturn(List.of(NotificationChannel.EMAIL, NotificationChannel.SMS));

        service.dispatchNotificationForInterestProduct(7L, request, "me@test.com");

        verify(producer).sendNotification(argThat(e -> e.getChannels().equals(List.of(NotificationChannel.EMAIL))));
    }

    @Test
    void 이메일_알림을_끈_회원에게는_등록_확인_메일도_보내지_않는다() {
        given(settings.getActiveChannels("me@test.com")).willReturn(List.of(NotificationChannel.DISCORD));

        service.dispatchNotificationForInterestProduct(7L, request, "me@test.com");

        verify(producer, never()).sendNotification(any());
    }

    @Test
    void 이벤트마다_다른_번호를_붙인다() {
        given(settings.getActiveChannels("me@test.com")).willReturn(List.of(NotificationChannel.EMAIL));

        service.dispatchNotificationForInterestProduct(7L, request, "me@test.com");
        for (int i = 0; i < 2; i++) {
            service.sendNotificationEvent("me@test.com", 7L, "", "재고 있음", NotificationType.STOCK_CHANGE, "RTX 5070", "https://store.test/1", 1L);
        }

        ArgumentCaptor<NotificationEvent> sent = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(producer, times(3)).sendNotification(sent.capture());
        assertThat(sent.getAllValues()).extracting(NotificationEvent::getEventId).doesNotHaveDuplicates()
                .allSatisfy(id -> assertThat(UUID.fromString(id)).isNotNull());
    }
}
