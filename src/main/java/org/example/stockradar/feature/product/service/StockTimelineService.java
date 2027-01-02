package org.example.stockradar.feature.product.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.product.dto.StockChange;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.repository.StockHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 최근 14일의 재고 기록으로 하루별 재고 비율(재고 띠, ADR 0024)과 재입고 시각을 구한다 (#235).
 * 날짜는 서버 시간대(한국 시간, Dockerfile의 TZ)의 자정으로 나눈다. 저장된 시각도 같은 시간대다.
 */
@Service
@RequiredArgsConstructor
public class StockTimelineService {

    /** 오늘을 포함한 날 수 */
    static final int DAYS = 14;

    private final StockHistoryRepository stockHistoryRepository;
    private final ProductStoreRepository productStoreRepository;

    /** 재고 띠에 쓰는 14일 */
    @Transactional(readOnly = true)
    public Map<Long, List<StockChange>> findChanges(Collection<Long> productStoreIds, LocalDateTime now) {
        return findChangesSince(productStoreIds, firstDay(now).atStartOfDay());
    }

    /** 제품마다 14일 재고 띠. 제품이 여럿이어도 한 번에 읽는다 (#263) */
    @Transactional(readOnly = true)
    public Map<Long, List<Integer>> findDailyStock(Collection<Long> productStoreIds, LocalDateTime now) {
        Map<Long, List<StockChange>> changes = findChanges(productStoreIds, now);
        Map<Long, List<Integer>> result = new HashMap<>();
        productStoreIds.forEach(id -> result.put(id, dailyStock(changes.getOrDefault(id, List.of()), now)));
        return result;
    }

    /**
     * 제품마다 from부터의 기록과 그 직전 기록 하나를 오래된 순으로 준다. 직전 기록은 기간을 시작할 때의 재고다.
     * 이력 전체를 읽지 않는다: 5분마다 바뀌는 체험 제품은 1년에 10만 줄이 넘는다.
     */
    @Transactional(readOnly = true)
    public Map<Long, List<StockChange>> findChangesSince(Collection<Long> productStoreIds, LocalDateTime from) {
        if (productStoreIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<StockChange>> changes = new HashMap<>();
        stockHistoryRepository.findLastBefore(productStoreIds, from)
                .forEach(change -> changes.computeIfAbsent(change.productStoreId(), id -> new ArrayList<>()).add(change));
        stockHistoryRepository.findSince(productStoreIds, from)
                .forEach(change -> changes.computeIfAbsent(change.productStoreId(), id -> new ArrayList<>()).add(change));

        // 1년 넘게 그대로라 이력이 지워진 제품(ADR 0013)은 지금 재고가 기간 내내 이어진 것으로 본다
        List<Long> withoutHistory = productStoreIds.stream().filter(id -> !changes.containsKey(id)).toList();
        if (!withoutHistory.isEmpty()) {
            for (ProductStore ps : productStoreRepository.findAllById(withoutHistory)) {
                changes.put(ps.getProductStoreId(), List.of(new StockChange(ps.getProductStoreId(), ps.getAvailability(), from)));
            }
        }
        return changes;
    }

    /**
     * 하루별로 재고가 있던 시간의 비율(0~100). 오늘이 마지막이고 지금까지만 센다. 첫 기록보다 앞선 날은 null.
     * 잠깐이라도 재고가 있었으면 1 이상, 잠깐이라도 없었으면 99 이하로 준다.
     */
    static List<Integer> dailyStock(List<StockChange> changes, LocalDateTime now) {
        List<Integer> result = new ArrayList<>(DAYS);
        for (int day = 0; day < DAYS; day++) {
            LocalDateTime start = firstDay(now).plusDays(day).atStartOfDay();
            LocalDateTime end = earlier(start.plusDays(1), now);
            long known = 0;
            long inStock = 0;
            StockChange last = null;
            for (int i = 0; i < changes.size(); i++) {
                StockChange change = changes.get(i);
                if (change.recordedAt().isAfter(end)) {
                    break;
                }
                last = change;
                LocalDateTime until = i + 1 < changes.size() ? earlier(changes.get(i + 1).recordedAt(), end) : end;
                LocalDateTime since = change.recordedAt().isAfter(start) ? change.recordedAt() : start;
                long millis = Math.max(Duration.between(since, until).toMillis(), 0);
                known += millis;
                if (change.inStock()) {
                    inStock += millis;
                }
            }
            if (known > 0) {
                result.add(percent(inStock, known));
            } else { // 오늘 막 처음 수집됐거나 방금 자정이 지났으면 지금 재고, 아니면 기록 전
                result.add(day == DAYS - 1 && last != null ? Integer.valueOf(last.inStock() ? 100 : 0) : null);
            }
        }
        return result;
    }

    private static int percent(long inStock, long known) {
        if (inStock == 0 || inStock == known) {
            return inStock == 0 ? 0 : 100;
        }
        return (int) Math.min(Math.max(Math.round(inStock * 100.0 / known), 1), 99);
    }

    /** 14일 안에서 품절이었다가 다시 들어온 마지막 시각. 처음 수집된 기록은 앞이 없으므로 재입고가 아니다 */
    static Optional<LocalDateTime> lastRestock(List<StockChange> changes) {
        for (int i = changes.size() - 1; i > 0; i--) {
            if (changes.get(i).inStock() && !changes.get(i - 1).inStock()) {
                return Optional.of(changes.get(i).recordedAt());
            }
        }
        return Optional.empty();
    }

    private static LocalDate firstDay(LocalDateTime now) {
        return now.toLocalDate().minusDays(DAYS - 1);
    }

    private static LocalDateTime earlier(LocalDateTime a, LocalDateTime b) {
        return a.isBefore(b) ? a : b;
    }
}
