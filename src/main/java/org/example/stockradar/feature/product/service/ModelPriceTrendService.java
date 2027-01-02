package org.example.stockradar.feature.product.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.demo.DemoCleanupScheduler;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ModelPriceTrendDto;
import org.example.stockradar.feature.product.dto.PriceChange;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.dto.StockChange;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.LongSummaryStatistics;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * 모델별 최근 30일 시세 (#247). 하루마다 그날 재고가 있던 제품의 최저가를 구한다.
 * 날짜는 StockTimelineService와 같이 서버 시간대(한국 시간)의 자정으로 나눈다.
 */
@Service
@RequiredArgsConstructor
public class ModelPriceTrendService {

    /** 오늘을 포함한 날 수 */
    static final int DAYS = 30;

    private final ProductStoreRepository productStoreRepository;
    private final PriceTimelineService priceTimelineService;
    private final StockTimelineService stockTimelineService;

    /**
     * 모델마다 전체 하나, 용량이 둘인 모델은 용량마다 하나씩 더 (#288). 용량을 모르는 제품은 전체에만 넣는다.
     * 5분마다 재고가 바뀌는 체험 제품(ADR 0020)은 뺀다
     */
    @Transactional(readOnly = true)
    public List<ModelPriceTrendDto> findTrends() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime from = firstDay(now).atStartOfDay();
        List<ProductResponseDto> products = productStoreRepository
                .findDtosByProductUrlNotLike(DemoCleanupScheduler.TRIAL_PRODUCT_URL).stream()
                .filter(p -> Arrays.stream(TrackedModel.values()).anyMatch(model -> model.matches(p.productName())))
                .toList();
        List<Long> ids = products.stream().map(ProductResponseDto::productStoreId).toList();
        Map<Long, List<StockChange>> stocks = stockTimelineService.findChangesSince(ids, from);
        Map<Long, List<PriceChange>> prices = findPriceChanges(products, from);

        return Arrays.stream(TrackedModel.values()).flatMap(model -> {
            List<ProductResponseDto> own = products.stream().filter(p -> model.matches(p.productName())).toList();
            Stream<ModelPriceTrendDto> whole = Stream.of(trend(model, null, own, stocks, prices, now));
            if (model.getMemoryGb().size() == 1) {
                return whole;
            }
            return Stream.concat(whole, model.getMemoryGb().stream().map(memoryGb -> trend(model, memoryGb,
                    own.stream().filter(p -> memoryGb.equals(p.memoryGb())).toList(), stocks, prices, now)));
        }).toList();
    }

    private static ModelPriceTrendDto trend(TrackedModel model, Integer memoryGb, List<ProductResponseDto> own,
                                            Map<Long, List<StockChange>> stocks, Map<Long, List<PriceChange>> prices, LocalDateTime now) {
        Long[] daily = new Long[DAYS];
        for (ProductResponseDto p : own) {
            // 오래 확인되지 않은 제품은 마지막으로 확인한 때까지만 안다 (#142)
            addLowest(daily, stocks.getOrDefault(p.productStoreId(), List.of()),
                    prices.getOrDefault(p.productStoreId(), List.of()), p.stale() ? p.lastUpdated() : now, now);
        }
        // 오늘 싼 제품이 품절되면 지금 최저가가 하루 최저가보다 높다. "지금 가격"이 최고가를 넘지 않게 함께 넣는다
        Stream<Long> current = own.stream().filter(ProductQueryService::isInStock).map(ProductResponseDto::price)
                .filter(price -> price != null && price > 0).min(Comparator.naturalOrder()).stream();
        LongSummaryStatistics range = Stream.concat(Arrays.stream(daily).filter(Objects::nonNull), current)
                .mapToLong(Long::longValue).summaryStatistics();
        boolean known = range.getCount() > 0;
        return new ModelPriceTrendDto(model.getSlug(), memoryGb, known ? range.getMin() : null, known ? range.getMax() : null, Arrays.asList(daily));
    }

    /** 제품마다 from부터의 기록과 그 직전 기록 하나. 1년 넘게 그대로라 이력이 지워진 제품(ADR 0013)은 현재가가 이어진 것으로 본다 */
    private Map<Long, List<PriceChange>> findPriceChanges(List<ProductResponseDto> products, LocalDateTime from) {
        Map<Long, List<PriceChange>> changes = priceTimelineService
                .findChangesSince(products.stream().map(ProductResponseDto::productStoreId).toList(), from);
        for (ProductResponseDto p : products) {
            if (p.price() != null) {
                changes.computeIfAbsent(p.productStoreId(), id -> List.of(new PriceChange(id, p.price(), from)));
            }
        }
        return changes;
    }

    /** 제품 하나의 재고가 있던 때의 가격을 하루 최저가에 넣는다. 기록은 오래된 순이고, 바뀐 값은 다음 기록까지 이어진다 */
    static void addLowest(Long[] daily, List<StockChange> stocks, List<PriceChange> prices, LocalDateTime knownUntil, LocalDateTime now) {
        LocalDate firstDay = firstDay(now);
        LocalDateTime from = firstDay.atStartOfDay();
        // 끝은 넣지 않는 구간으로 다루므로, 마지막 순간에 바뀐 값도 들어가게 1나노초 더한다
        LocalDateTime end = knownUntil.plusNanos(1);
        for (int i = 0; i < stocks.size(); i++) {
            if (!stocks.get(i).inStock()) {
                continue;
            }
            LocalDateTime inStockUntil = nextAt(stocks, i, StockChange::recordedAt, end);
            for (int j = 0; j < prices.size(); j++) {
                LocalDateTime since = Collections.max(List.of(from, stocks.get(i).recordedAt(), prices.get(j).recordedAt()));
                LocalDateTime until = Collections.min(List.of(inStockUntil, nextAt(prices, j, PriceChange::recordedAt, end)));
                if (!since.isBefore(until)) {
                    continue;
                }
                long lastDay = ChronoUnit.DAYS.between(firstDay, until.minusNanos(1).toLocalDate());
                for (int day = (int) ChronoUnit.DAYS.between(firstDay, since.toLocalDate()); day <= lastDay; day++) {
                    daily[day] = daily[day] == null ? prices.get(j).price() : Long.valueOf(Math.min(daily[day], prices.get(j).price()));
                }
            }
        }
    }

    /** 다음 기록의 시각. 마지막 기록이면 end, 다음 기록이 end보다 늦어도 end */
    private static <T> LocalDateTime nextAt(List<T> changes, int index, Function<T, LocalDateTime> at, LocalDateTime end) {
        if (index + 1 == changes.size()) {
            return end;
        }
        LocalDateTime next = at.apply(changes.get(index + 1));
        return next.isBefore(end) ? next : end;
    }

    private static LocalDate firstDay(LocalDateTime now) {
        return now.toLocalDate().minusDays(DAYS - 1);
    }
}
