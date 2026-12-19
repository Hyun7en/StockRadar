package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.product.StockFreshness;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.notification.dto.InterestProductRequestDto;
import org.example.stockradar.feature.notification.dto.InterestProductResponseDto;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * @author Hyun7en
 */

//관심 상품 관련 로직 service
@Service
@RequiredArgsConstructor
public class InterestProductService {

    private final ProductStoreRepository productStoreRepository;
    private final InterestProductRepository interestProductRepository;

    //관심상품 추가
    @Transactional(rollbackFor = Exception.class)
    public Long registerInterestProduct(InterestProductRequestDto request, Member member) {
        // 판매처 상품 조회
        ProductStore productStore = productStoreRepository.findById(request.getProductStoreId())
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));

        // 이미 등록된 관심 상품이 있는지 확인
        boolean exists = interestProductRepository.existsByMemberAndProductStore(member, productStore);
        if (exists) {
            // 이미 등록된 경우, 별도의 예외를 던지거나 그냥 등록되지 않았다는 메시지를 반환할 수 있음
            throw new BusinessException(ErrorCode.DUPLICATE_INTEREST_PRODUCT);
        }

        // InterestProduct 엔터티 생성
        InterestProduct interestProduct = InterestProduct.builder()
                .member(member)
                .productStore(productStore)
                .build();

        // 관심 상품 저장
        InterestProduct saved = interestProductRepository.save(interestProduct);

        // 저장된 관심 상품의 ID 반환
        return saved.getId();
    }

    //관심상품 조회
    @Transactional(readOnly = true)
    public Page<InterestProductResponseDto> getInterestProductsByMemberId(String memberId, Pageable pageable) {
        return interestProductRepository.findByMember_MemberId(memberId, pageable)
                .map(interestProduct -> {
                    ProductStore productStore = interestProduct.getProductStore();
                    return InterestProductResponseDto.builder()
                            .productStoreId(productStore.getProductStoreId())
                            .productName(productStore.getProduct().getProductName())
                            .category(productStore.getProduct().getCategory() != null
                                    ? productStore.getProduct().getCategory().getCategoryName() : null)
                            .productUrl(productStore.getProductUrl())
                            .availability(productStore.getAvailability())
                            .stale(StockFreshness.isStale(productStore.getLastUpdated()))
                            .build();
                });
    }

    //관심상품 삭제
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
