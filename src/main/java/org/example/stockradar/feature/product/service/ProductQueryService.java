package org.example.stockradar.feature.product.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.PriceHistoryRepository;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.repository.StockHistoryRepository;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ProductHistoryDto;
import org.example.stockradar.feature.product.dto.ProductHistoryDto.PricePoint;
import org.example.stockradar.feature.product.dto.ProductHistoryDto.StockPoint;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * 모델별 판매처 상품 조회 (기존 모델별 서비스 3종을 대체)
 */
@Service
@RequiredArgsConstructor
public class ProductQueryService {

    /** 이력 보관 기간과 같다 (ADR 0013) */
    private static final int MAX_HISTORY_DAYS = 365;

    /** 재고 있는 상품 먼저(확인 안 된 상품은 뒤로), 그 안에서 가격 낮은 순. 가격 없는(품절) 상품은 뒤로 */
    private static final Comparator<ProductResponseDto> DISPLAY_ORDER = Comparator
            .comparing((ProductResponseDto p) -> p.getAvailability() == null || p.getAvailability() <= 0 || p.isStale())
            .thenComparing(ProductResponseDto::getPrice, Comparator.nullsLast(Comparator.naturalOrder()));

    private final ProductStoreRepository productStoreRepository;
    private final PriceHistoryRepository priceHistoryRepository;
    private final StockHistoryRepository stockHistoryRepository;

    @Transactional(readOnly = true)
    public List<ProductResponseDto> findByModel(TrackedModel model) {
        return productStoreRepository.findDtosByProductNameContaining(model.getSearchToken()).stream()
                .filter(product -> model.matches(product.getProductName()))
                .sorted(DISPLAY_ORDER)
                .toList();
    }

    /** 최근 days일의 가격·재고 변화. 이력이 없으면(1년 넘게 그대로) 현재 값이 기간 내내 이어진 것으로 본다 */
    @Transactional(readOnly = true)
    public ProductHistoryDto findHistory(Long productStoreId, int days) {
        if (days < 1 || days > MAX_HISTORY_DAYS) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "기간은 1~" + MAX_HISTORY_DAYS + "일이어야 합니다.");
        }
        ProductStore productStore = productStoreRepository.findById(productStoreId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        LocalDateTime to = LocalDateTime.now();
        LocalDateTime from = to.minusDays(days);

        List<PricePoint> prices = priceHistoryRepository
                .findByProductStore_ProductStoreIdOrderByRecordedAtAsc(productStoreId).stream()
                .map(h -> new PricePoint(h.getRecordedAt(), h.getPrice())).toList();
        if (prices.isEmpty() && productStore.getCurrentPrice() != null) {
            prices = List.of(new PricePoint(from, productStore.getCurrentPrice()));
        }
        List<StockPoint> stocks = stockHistoryRepository
                .findByProductStore_ProductStoreIdOrderByRecordedAtAsc(productStoreId).stream()
                .map(h -> new StockPoint(h.getRecordedAt(), h.getAvailability() > 0)).toList();
        if (stocks.isEmpty()) {
            stocks = List.of(new StockPoint(from, productStore.getAvailability() > 0));
        }
        return new ProductHistoryDto(from, to,
                startingAt(from, prices, PricePoint::at, (at, p) -> new PricePoint(at, p.price())),
                startingAt(from, stocks, StockPoint::at, (at, s) -> new StockPoint(at, s.inStock())));
    }

    /** from 이전의 마지막 기록을 from 시각으로 옮겨 시작 값으로 쓰고, 그보다 오래된 기록은 버린다 */
    private static <T> List<T> startingAt(LocalDateTime from, List<T> points,
                                          Function<T, LocalDateTime> at, BiFunction<LocalDateTime, T, T> moveTo) {
        List<T> result = new ArrayList<>();
        for (T point : points) {
            if (at.apply(point).isAfter(from)) {
                result.add(point);
            } else {
                result.clear();
                result.add(moveTo.apply(from, point));
            }
        }
        return result;
    }
}
