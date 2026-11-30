package org.example.stockradar.feature.crawl.scheduler;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.service.RedisSmtpService;
import org.example.stockradar.feature.crawl.entity.ProductStore;
import org.example.stockradar.feature.crawl.repository.ProductStoreRepository;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.feature.notification.service.NotificationService;
import org.example.stockradar.feature.product.dto.ProductCacheDto;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@Slf4j
@RequiredArgsConstructor
public class ProductStockScheduler {

    private final ProductStoreRepository productStoreRepository;
    private final RedisTemplate<String, Object> redisTemplate;
    private static final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final InterestProductRepository interestProductRepository;
    private final NotificationService notificationService;
    private final RedisSmtpService redisSmtpService;
    private final AtomicBoolean isChecking = new AtomicBoolean(false);

    // 정적 데이터와 재고 상태를 위한 별도의 캐시 키 프리픽스
    private static final String STATIC_DATA_CACHE_PREFIX = "product-store:static:";
    private static final String STOCK_STATUS_CACHE_PREFIX = "product-store:stock:";

    // 동시 실행 방지를 위한 플래그
    private final AtomicBoolean isRunning = new AtomicBoolean(false);
    private final AtomicBoolean isStaticCachingRunning = new AtomicBoolean(false);

    // 정적 데이터 캐시 키 생성
    private String createStaticDataCacheKey(Long productStoreId) {
        return STATIC_DATA_CACHE_PREFIX + productStoreId;
    }

    // 재고 상태 캐시 키 생성
    private String createStockStatusCacheKey(Long productStoreId) {
        return STOCK_STATUS_CACHE_PREFIX + productStoreId;
    }

    // 서버 시작 시 실행 - 데이터 캐싱
    @PostConstruct
    public void initStaticDataCaching() {
        cacheProductStaticData();
        cacheProductStockStatus();
    }

    // 1주일마다 실행 - 정적 데이터 갱신 (매주 같은 시간)
    @Scheduled(cron = "0 0 0 * * 0") // 매주 일요일 자정에 실행
    public void weeklyStaticDataCaching() {
        cacheProductStaticData();
    }

    // 정적 데이터 캐싱 메서드
    public void cacheProductStaticData() {
        // 이미 실행 중인지 확인
        if (!isStaticCachingRunning.compareAndSet(false, true)) {
            return;
        }


        try {
            // 모든 제품의 정보 조회
            List<ProductStore> productStores = productStoreRepository.findAllWithProduct();

            if (productStores.isEmpty()) {
                return;
            }

            int cachedCount = 0;

            for (ProductStore productStore : productStores) {
                try {
                    if (productStore.getProductStoreId() != null) {
                        // 정적 데이터만 캐싱
                        String cacheKey = createStaticDataCacheKey(productStore.getProductStoreId());

                        ProductCacheDto staticDataDto = ProductCacheDto.builder()
                                .productStoreId(productStore.getProductStoreId())
                                .productId(productStore.getProduct().getProductId())
                                .productName(productStore.getProduct().getProductName())
                                .productUrl(productStore.getProductUrl())
                                .price(productStore.getCurrentPrice())
                                .build();

                        // TTL 1주일로 설정
                        redisTemplate.opsForValue().set(cacheKey, staticDataDto, Duration.ofDays(7));
                        cachedCount++;

                    }
                } catch (Exception e) {
                    log.error("판매처 상품 ID {} 정적 데이터 캐싱 중 오류", productStore.getProductStoreId(), e);
                }
            }


        } catch (Exception e) {

        } finally {
            isStaticCachingRunning.set(false);
        }
    }

    // 매 1분마다 실행 - 재고 상태 갱신
    @Scheduled(cron = "0 */1 * * * *")
    public void cacheProductStockStatus() {
        // 이미 실행 중인지 확인
        if (!isRunning.compareAndSet(false, true)) {
            throw new BusinessException(ErrorCode.CONCURRENT_SCHEDULER_CONFLICT);
        }


        try {
            // 모든 제품의 재고 상태를 조회
            List<ProductStore> productStores = productStoreRepository.findAllWithProduct();

            // 아직 크롤링된 상품이 없으면 할 일이 없음 (서버 시작 시에도 호출되므로 예외를 던지지 않음)
            if (productStores.isEmpty()) {
                return;
            }

            int updatedCount = 0;

            for (ProductStore productStore : productStores) {
                try {
                    if (productStore.getProductStoreId() != null) {
                        String stockCacheKey = createStockStatusCacheKey(productStore.getProductStoreId());

                        // 재고 상태 변경 감지 및 알림 전송, 최신 재고 상태를 반환받음
                        Integer availability = checkAndSendStockChangeNotification(productStore);

                        Long price = productStore.getCurrentPrice();

                        // 재고 상태만 포함하는 객체 생성
                        ProductCacheDto stockStatusDto = ProductCacheDto.builder()
                                .availability(availability)
                                .price(price)
                                .lastUpdated(LocalDateTime.now())
                                .build();

                        // TTL 6분으로 설정 (재고 상태는 짧게 유지)
                        redisTemplate.opsForValue().set(stockCacheKey, stockStatusDto, Duration.ofMinutes(6));
                        updatedCount++;

                    }
                } catch (Exception e) {
                    log.error("판매처 상품 ID {} 재고 상태 캐싱 중 오류", productStore.getProductStoreId(), e);
                }
            }


        } catch (Exception e) {
            throw new BusinessException(ErrorCode.SCHEDULER_EXECUTION_FAILED);
        } finally {
            isRunning.set(false);
        }
    }

    /**
     * 주어진 제품의 DB에 저장된 마지막 알림 전송 상태와 현재 재고 상태를 비교하여,
     * 변경된 경우 알림 이벤트를 생성 및 전송하고, DB의 lastNotifiedAvailability를 업데이트합니다.
     * @param productStore 대상 판매처 상품
     * @return 현재 재고 상태 (0: 재고 없음, 1: 재고 있음)
     */
    private Integer checkAndSendStockChangeNotification(ProductStore productStore) {
        // DB에 저장된 마지막 알림 전송 시의 재고 상태
        Integer oldAvailability = productStore.getLastNotifiedAvailability();
        // DB의 현재 재고 상태 (예: 0: 재고 없음, 1: 재고 있음)
        Integer newAvailability = productStore.getAvailability();
        Long productStoreId = productStore.getProductStoreId();

        // 최초 알림 전송 전(초기 로딩)인 경우, 알림 전송 없이 상태만 업데이트
        if (oldAvailability == null) {
            productStore.setLastNotifiedAvailability(newAvailability);
            productStoreRepository.save(productStore);
            log.info("판매처 상품 ID {} 최초 알림 상태 설정: {}", productStoreId, newAvailability);
        }
        // 이전 알림 상태와 현재 상태가 다르면 알림 전송
        else if (!oldAvailability.equals(newAvailability)) {
            String oldStatus = (oldAvailability == 1) ? "재고 있음" : "재고 없음";
            String newStatus = (newAvailability == 1) ? "재고 있음" : "재고 없음";
            log.info("판매처 상품 ID {} 재고 상태 변경 감지: {} -> {}", productStoreId, oldStatus, newStatus);

            // 해당 판매처 상품에 관심을 등록한 모든 사용자에게 unified 알림 전송 처리
            List<InterestProduct> interestProducts = interestProductRepository.findWithMemberByProductStoreId(productStoreId);
            if (!interestProducts.isEmpty()) {
                for (InterestProduct interestProduct : interestProducts) {
                    // 각 관심 상품 등록 정보에서 회원의 식별정보(이메일)를 가져옴
                    String memberId = interestProduct.getMember().getMemberId();
                    Long interestProductId = interestProduct.getId();
                    // messageContent는 내부에서 채널별로 생성되므로 빈 문자열로 전달합니다.
                    notificationService.sendNotificationEvent(
                            memberId,
                            interestProductId,
                            "",           // messageContent: 내부에서 생성하도록 빈 값 전달
                            newStatus,    // 재고 상태를 텍스트("재고 있음"/"재고 없음")로 전달
                            "stockChange",
                            productStore.getProduct().getProductName(),
                            productStore.getProductUrl()
                    );
                }
            } else {
                log.info("판매처 상품 ID {} 에 대해 관심 상품 등록된 사용자가 없습니다.", productStoreId);
            }

            // 마지막 알림 전송 상태 업데이트
            productStore.setLastNotifiedAvailability(newAvailability);
            productStore.setLastNotifiedAt(LocalDateTime.now());
            productStoreRepository.save(productStore);
        }

        return newAvailability;
    }
    // 5분마다 Redis 연결 상태 체크
    @Scheduled(cron = "0 */5 * * * *")
    public void scheduledRedisHealthCheck() {
        checkRedisConnection();
    }

    private void checkRedisConnection() {
        if (!isChecking.compareAndSet(false, true)) {
            log.warn("이미 Redis 연결 확인 작업이 실행 중입니다.");
            return;
        }

        try {
            log.info("Redis 연결 상태 확인 시작 - {}", LocalDateTime.now());
            boolean isConnected = redisSmtpService.checkRedisConnection();

            if (isConnected) {
                log.info("Redis 연결 상태 정상 [{}]", LocalDateTime.now());
            } else {
                log.error("Redis 연결 실패 - 마지막 확인 시간: {}", LocalDateTime.now());
            }
        } catch (Exception e) {
            log.error("Redis 연결 확인 중 오류 발생: {}", e.getMessage());
        } finally {
            isChecking.set(false);
        }
    }



}
