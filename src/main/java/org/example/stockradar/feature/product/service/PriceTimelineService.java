package org.example.stockradar.feature.product.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.product.dto.PriceChange;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.repository.PriceHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 가격 기록을 기간만큼 읽고, 지금 가격이 최근 90일 중 가장 싼지(#249)와 30일 전 가격(#354)을 정한다 */
@Service
@RequiredArgsConstructor
public class PriceTimelineService {

    private static final int LOWEST_DAYS = 90;
    private static final int MONTH_DAYS = 30;

    private final PriceHistoryRepository priceHistoryRepository;

    /** 제품마다 from부터의 기록과 그 직전 기록 하나를 오래된 순으로 준다. 이력이 없는 제품은 넣지 않는다 */
    @Transactional(readOnly = true)
    public Map<Long, List<PriceChange>> findChangesSince(Collection<Long> productStoreIds, LocalDateTime from) {
        if (productStoreIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<PriceChange>> changes = new HashMap<>();
        priceHistoryRepository.findLastBefore(productStoreIds, from)
                .forEach(change -> changes.computeIfAbsent(change.productStoreId(), id -> new ArrayList<>()).add(change));
        priceHistoryRepository.findSince(productStoreIds, from)
                .forEach(change -> changes.computeIfAbsent(change.productStoreId(), id -> new ArrayList<>()).add(change));
        return changes;
    }

    /** monthAgo: 30일 전에 유효하던 가격. 그때 기록이 없으면 null */
    public record PriceSummary(boolean lowest, Long monthAgo) {
    }

    /** 지금 살 수 있고 가격을 아는 제품마다 지난 가격과 견준 것. 품절이거나 기록이 없는 제품은 넣지 않는다 */
    @Transactional(readOnly = true)
    public Map<Long, PriceSummary> summarize(Collection<ProductResponseDto> products, LocalDateTime now) {
        LocalDateTime from = now.minusDays(LOWEST_DAYS);
        Map<Long, Long> prices = products.stream()
                .filter(p -> ProductQueryService.isInStock(p) && p.getPrice() != null)
                .collect(Collectors.toMap(ProductResponseDto::getProductStoreId, ProductResponseDto::getPrice, (a, b) -> a));
        return findChangesSince(prices.keySet(), from).entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e ->
                new PriceSummary(isLowest(prices.get(e.getKey()), e.getValue(), from), priceAt(now.minusDays(MONTH_DAYS), e.getValue()))));
    }

    /** at에 유효하던 가격: at이거나 그보다 앞선 마지막 기록. changes는 오래된 순 */
    static Long priceAt(LocalDateTime at, List<PriceChange> changes) {
        return changes.stream().filter(change -> !change.recordedAt().isAfter(at)).reduce((earlier, later) -> later).map(PriceChange::price).orElse(null);
    }

    /**
     * 가격 그래프에 더 싼 값이 보이는데 최저가라고 하지 않도록 품절이던 때의 가격도 함께 본다.
     * 기록이 from보다 늦게 시작하면 알 수 없고, 내내 같은 가격이면 싸진 것이 아니므로 둘 다 false.
     */
    static boolean isLowest(long price, List<PriceChange> changes, LocalDateTime from) {
        return !changes.isEmpty() && !changes.get(0).recordedAt().isAfter(from)
                && changes.stream().allMatch(change -> price <= change.price())
                && changes.stream().anyMatch(change -> price < change.price());
    }
}
