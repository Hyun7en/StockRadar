package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.product.StockChangedEvent;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.feature.notification.dto.InterestProductRequestDto;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** 알림 이벤트를 만들어 Kafka 채널별 토픽으로 발행한다. 설정은 NotificationSettingService, 실제 발송과 이력 기록은 NotificationDeliveryService */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final NotificationSettingService notificationSettingService;
    private final MemberRepository memberRepository;
    private final ProductStoreRepository productStoreRepository;
    private final KafkaNotificationProducer kafkaNotificationProducer;
    private final InterestProductRepository interestProductRepository;

    /** 재고 상태를 바꾸는 트랜잭션 안에서 받는다. 발행이 실패하면 재고 상태도 되돌아가 다음 주기에 다시 시도한다 */
    @EventListener
    public void onStockChanged(StockChangedEvent change) {
        ProductStore productStore = productStoreRepository.findWithProductById(change.productStoreId())
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        for (InterestProduct interest : interestProductRepository.findWithMemberByProductStoreId(change.productStoreId())) {
            sendNotificationEvent(interest.getMember().getMemberId(), interest.getId(), "",
                    change.availability() == 1 ? "재고 있음" : "재고 없음", NotificationType.STOCK_CHANGE,
                    productStore.getProduct().getProductName(), productStore.getProductUrl(), change.productStoreId());
        }
    }

    /**
     * 관심 상품 등록 후 알림 전송을 비동기적으로 처리합니다.
     * (등록 알림: EMAIL로만 발송 sms는 비용적 부담이 있으므로)
     *
     * @param interestProductId 등록된 관심 상품의 ID
     * @param request           관심 상품 등록 요청 DTO (상품 ID 등 포함)
     * @param memberId          현재 로그인한 회원의 식별자 (이메일 주소로 사용)
     */
    @Async
    @Transactional(rollbackFor = Exception.class)
    public void dispatchNotificationForInterestProduct(Long interestProductId, InterestProductRequestDto request, String memberId) {
        // 이메일 알림을 끈 회원에게는 등록 확인 메일도 보내지 않는다 (#175)
        if (!notificationSettingService.getActiveChannels(memberId).contains(NotificationChannel.EMAIL)) {
            return;
        }
        Member member = memberRepository.findByMemberId(memberId);
        ProductStore productStore = productStoreRepository.findWithProductById(request.getProductStoreId())
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        String productName = productStore.getProduct().getProductName();
        String productUrl = productStore.getProductUrl();

        // EMAIL만 포함된 채널 리스트 생성
        List<NotificationChannel> channels = List.of(NotificationChannel.EMAIL);

        NotificationEvent event = NotificationEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .interestProductId(interestProductId)
                .productStoreId(productStore.getProductStoreId())
                .memberId(member.getMemberId())       // 연락처는 consumer에서 memberId로 조회
                .messageContent("")
                .channels(channels)
                // 알림 전송에 필요한 세부 정보 전달
                .notificationType(NotificationType.REGISTRATION)
                .productName(productName)
                .productUrl(productUrl)
                .stockStatus("")                       // 등록 알림에서는 재고 상태가 없으므로 빈 문자열
                .build();

        kafkaNotificationProducer.sendNotification(event);
        log.info("관심 상품 등록 알림 이벤트 비동기 전송 완료: {}", event);
    }

    /**
     * 재고 상태 변경 시 알림 이벤트를 전송합니다.
     * (DB에 저장된 활성화된 알림 설정에 따라 전송)
     *
     * @param memberId         회원 식별자 (예: 이메일)
     * @param interestProductId 관심 상품 ID
     * @param messageContent   재고 상태 변경 알림 메시지 내용 (기존 코드 사용 시)
     * @param stockStatus      현재 재고 상태 (예: '재고 있음', '재고 없음')
     * @param notificationType 알림 유형
     * @param productName      상품 이름
     * @param productUrl       상품 URL
     * @param productStoreId   판매처 상품 ID (발송 이력 기준)
     */
    @Transactional(rollbackFor = Exception.class)
    public void sendNotificationEvent(String memberId, Long interestProductId, String messageContent, String stockStatus, NotificationType notificationType, String productName, String productUrl, Long productStoreId) {
        List<NotificationChannel> channels = notificationSettingService.getActiveChannels(memberId);

        NotificationEvent event = NotificationEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .interestProductId(interestProductId)
                .productStoreId(productStoreId)
                .memberId(memberId)
                .messageContent(messageContent) // 메시지 콘텐츠를 직접 전달할 수도 있지만, unified 로직에서 재생성 가능하도록 기본값으로 비워둘 수도 있습니다.
                .channels(channels)
                .notificationType(notificationType)
                .productName(productName)
                .productUrl(productUrl)
                .stockStatus(stockStatus)
                .build();

        kafkaNotificationProducer.sendNotification(event);
        log.info("재고 변경 알림 이벤트 전송: {}", event);
    }
}
