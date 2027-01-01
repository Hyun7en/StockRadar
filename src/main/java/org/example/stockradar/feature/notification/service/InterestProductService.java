package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.product.StockFreshness;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.service.StockTimelineService;
import org.example.stockradar.feature.notification.dto.InterestProductRequestDto;
import org.example.stockradar.feature.notification.dto.InterestProductResponseDto;
import org.example.stockradar.feature.notification.dto.TrackedProductDto;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * @author Hyun7en
 */

//관심 제품 관련 로직 service
@Service
@RequiredArgsConstructor
public class InterestProductService {

    private final ProductStoreRepository productStoreRepository;
    private final InterestProductRepository interestProductRepository;
    private final StockTimelineService stockTimelineService;
    private final NotificationOutboxService notificationOutboxService;

    //관심 제품 추가. 목표가를 함께 정할 수 있고, 받을 수 없는 목표가면 등록하지 않는다 (#249)
    @Transactional(rollbackFor = Exception.class)
    public Long registerInterestProduct(InterestProductRequestDto request, Member member) {
        // 판매처 제품 조회
        ProductStore productStore = productStoreRepository.findById(request.getProductStoreId())
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));

        // 이미 등록된 관심 제품이 있는지 확인
        boolean exists = interestProductRepository.existsByMemberAndProductStore(member, productStore);
        if (exists) {
            // 이미 등록된 경우, 별도의 예외를 던지거나 그냥 등록되지 않았다는 메시지를 반환할 수 있음
            throw new BusinessException(ErrorCode.DUPLICATE_INTEREST_PRODUCT);
        }

        requireBelowCurrentPrice(request.getTargetPrice(), productStore);

        // InterestProduct 엔터티 생성
        InterestProduct interestProduct = InterestProduct.builder()
                .member(member)
                .productStore(productStore)
                .targetPrice(request.getTargetPrice())
                .build();

        // 관심 제품 저장
        InterestProduct saved = interestProductRepository.save(interestProduct);

        // 등록 확인 메일
        notificationOutboxService.saveRegistration(saved);

        // 저장된 관심 제품의 ID 반환
        return saved.getId();
    }

    //관심 제품 조회
    @Transactional(readOnly = true)
    public Page<InterestProductResponseDto> getInterestProductsByMemberId(String memberId, Pageable pageable) {
        Page<InterestProduct> interests = interestProductRepository.findByMember_MemberId(memberId, pageable);
        Map<Long, List<Integer>> dailyStock = stockTimelineService.findDailyStock(
                interests.map(interest -> interest.getProductStore().getProductStoreId()).getContent(), LocalDateTime.now());
        return interests.map(interestProduct -> {
            ProductStore productStore = interestProduct.getProductStore();
            return InterestProductResponseDto.builder()
                    .productStoreId(productStore.getProductStoreId())
                    .productName(productStore.getProduct().getProductName())
                    .category(productStore.getProduct().getCategory() != null
                            ? productStore.getProduct().getCategory().getCategoryName() : null)
                    .productUrl(productStore.getProductUrl())
                    .storeName(productStore.getStore().getName())
                    .availability(productStore.getAvailability())
                    .stale(StockFreshness.isStale(productStore.getLastUpdated()))
                    .currentPrice(productStore.getCurrentPrice())
                    .targetPrice(interestProduct.getTargetPrice())
                    .dailyStock(dailyStock.get(productStore.getProductStoreId()))
                    .build();
        });
    }

    /** 알림 받는 제품 전부의 번호와 목표가. 페이지로 나누지 않는다 (#247) */
    @Transactional(readOnly = true)
    public List<TrackedProductDto> getTrackedProducts(String memberId) {
        return interestProductRepository.findTrackedProducts(memberId);
    }

    /** 목표가를 정하거나(원) 끈다(null) */
    @Transactional(rollbackFor = Exception.class)
    public void changeTargetPrice(Long productStoreId, String memberId, Long targetPrice) {
        InterestProduct interestProduct = interestProductRepository.findForUpdate(memberId, productStoreId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTEREST_PRODUCT_NOT_FOUND));
        requireBelowCurrentPrice(targetPrice, interestProduct.getProductStore());
        interestProduct.changeTargetPrice(targetPrice);
    }

    /** 이미 목표가 이하인 값은 알림이 바로 가 버리므로 받지 않는다 (#162) */
    private static void requireBelowCurrentPrice(Long targetPrice, ProductStore productStore) {
        Long price = productStore.getCurrentPrice();
        boolean buyable = productStore.getAvailability() == 1 && !StockFreshness.isStale(productStore.getLastUpdated());
        if (targetPrice != null && buyable && price != null && targetPrice >= price) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, String.format("지금 가격(%,d원)보다 낮은 금액을 입력해 주세요.", price));
        }
    }

    //관심 제품 삭제
    @Transactional(rollbackFor = Exception.class)
    public Long deleteInterestProduct(Long productStoreId, String memberId) {
        InterestProduct interestProduct = interestProductRepository
                .findByMember_MemberIdAndProductStore_ProductStoreId(memberId, productStoreId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTEREST_PRODUCT_NOT_FOUND));
        Long interestProductId = interestProduct.getId();
        interestProductRepository.delete(interestProduct);
        return interestProductId;
    }

}
