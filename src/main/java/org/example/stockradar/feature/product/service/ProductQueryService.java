package org.example.stockradar.feature.product.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.demo.DemoCleanupScheduler;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ModelCardDto;
import org.example.stockradar.feature.product.dto.ProductDetailDto;
import org.example.stockradar.feature.product.dto.ProductHistoryDto;
import org.example.stockradar.feature.product.dto.ProductHistoryDto.PricePoint;
import org.example.stockradar.feature.product.dto.ProductHistoryDto.StockPoint;
import org.example.stockradar.feature.product.dto.ProductItemDto;
import org.example.stockradar.feature.product.dto.ProductModelDto;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.dto.RestockBoardDto;
import org.example.stockradar.feature.product.dto.StockChange;
import org.example.stockradar.feature.product.service.PriceTimelineService.PriceSummary;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * 모델별 판매처 제품 조회 (기존 모델별 서비스 3종을 대체)
 */
@Service
@RequiredArgsConstructor
public class ProductQueryService {

    /** 이력 보관 기간과 같다 (ADR 0013) */
    private static final int MAX_HISTORY_DAYS = 365;

    /** 홈에 보여 줄 제품 수 */
    private static final int BOARD_SIZE = 10;
    private static final int AVAILABLE_SIZE = 4;

    /** 상세에 보여 줄 같은 모델의 다른 카드 수 */
    private static final int OTHER_CARDS_SIZE = 3;

    /** 재고 있는 제품 먼저(확인 안 된 제품은 뒤로), 그 안에서 가격 낮은 순. 가격 없는(품절) 제품은 뒤로 */
    private static final Comparator<ProductResponseDto> DISPLAY_ORDER = Comparator
            .comparing((ProductResponseDto p) -> !isInStock(p))
            .thenComparing(ProductResponseDto::price, Comparator.nullsLast(Comparator.naturalOrder()));

    private final ProductStoreRepository productStoreRepository;
    private final StockTimelineService stockTimelineService;
    private final PriceTimelineService priceTimelineService;

    /** 오래 확인되지 않은 제품은 마지막 재고를 믿을 수 없다 (#142) */
    static boolean isInStock(ProductResponseDto product) {
        return product.availability() != null && product.availability() > 0 && !product.stale();
    }

    /** 5분마다 재고가 바뀌는 체험 제품(ADR 0020)을 뺀 제품. 넣으면 재입고 목록의 맨 위와 시세를 늘 차지한다 */
    private List<ProductResponseDto> findRealProducts() {
        return productStoreRepository.findDtosByProductUrlNotLike(DemoCleanupScheduler.TRIAL_PRODUCT_URL);
    }

    /** 추적 모델마다 제품 수, 지금 재고가 있는 제품 수와 최저가. 체험 제품은 세지 않는다 (#247) */
    @Transactional(readOnly = true)
    public List<ProductModelDto> findModels() {
        List<ProductResponseDto> all = findRealProducts();
        return Arrays.stream(TrackedModel.values()).map(model -> {
            List<ProductResponseDto> products = all.stream().filter(p -> model.matches(p.productName())).toList();
            List<ProductResponseDto> inStock = products.stream().filter(ProductQueryService::isInStock).toList();
            return ProductModelDto.of(model, products.size(), inStock.size(), lowestPrice(inStock));
        }).toList();
    }

    /** 카드(모델 + 메모리 용량)마다 사양, 제품 수, 지금 재고·최저가. 용량을 모르는 제품은 어느 카드에도 넣지 않는다 (#253) */
    @Transactional(readOnly = true)
    public List<ModelCardDto> findCards() {
        List<ProductResponseDto> all = findRealProducts();
        return Arrays.stream(TrackedModel.values()).flatMap(model -> model.getSpecs().stream().map(spec -> {
            List<ProductResponseDto> products = all.stream()
                    .filter(p -> model.matches(p.productName()) && Objects.equals(p.memoryGb(), spec.memoryGb())).toList();
            List<ProductResponseDto> inStock = products.stream().filter(ProductQueryService::isInStock).toList();
            return ModelCardDto.of(model, spec, products.size(), inStock.size(), lowestPrice(inStock));
        })).toList();
    }

    private static Long lowestPrice(List<ProductResponseDto> products) {
        return products.stream().map(ProductResponseDto::price)
                .filter(price -> price != null && price > 0).min(Comparator.naturalOrder()).orElse(null);
    }

    /** 최근 14일에 다시 들어온 제품과 지금 살 수 있는 제품 */
    @Transactional(readOnly = true)
    public RestockBoardDto findRestocks() {
        LocalDateTime now = LocalDateTime.now();
        List<ProductResponseDto> products = findRealProducts().stream()
                .filter(p -> Arrays.stream(TrackedModel.values()).anyMatch(model -> model.matches(p.productName())))
                .sorted(DISPLAY_ORDER)
                .toList();
        Map<Long, List<StockChange>> changes = stockTimelineService
                .findChanges(products.stream().map(ProductResponseDto::productStoreId).toList(), now);

        Map<Long, LocalDateTime> restockedAt = new HashMap<>();
        changes.forEach((id, own) -> StockTimelineService.lastRestock(own).ifPresent(at -> restockedAt.put(id, at)));
        Comparator<ProductResponseDto> latestRestock = Comparator.comparing(
                (ProductResponseDto p) -> restockedAt.get(p.productStoreId()), Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(DISPLAY_ORDER);

        List<ProductResponseDto> restocks = products.stream()
                .filter(p -> restockedAt.containsKey(p.productStoreId()))
                .sorted(latestRestock)
                .limit(BOARD_SIZE).toList();
        // 모델마다 가장 싼 것 하나 (products가 DISPLAY_ORDER로 정렬돼 있다)
        List<ProductResponseDto> available = Arrays.stream(TrackedModel.values())
                .flatMap(model -> products.stream()
                        .filter(p -> isInStock(p) && model.matches(p.productName()))
                        .limit(1))
                .sorted(latestRestock)
                .limit(AVAILABLE_SIZE).toList();
        // 가격 기록은 90일을 읽으므로 화면에 나가는 제품만 본다
        Map<Long, PriceSummary> summaries = priceTimelineService.summarize(Stream.concat(restocks.stream(), available.stream()).toList(), now);
        return new RestockBoardDto(toItems(restocks, changes, summaries, now), toItems(available, changes, summaries, now));
    }

    private static List<ProductItemDto> toItems(List<ProductResponseDto> products, Map<Long, List<StockChange>> changes,
                                                Map<Long, PriceSummary> summaries, LocalDateTime now) {
        return products.stream().map(p -> {
            List<StockChange> own = changes.getOrDefault(p.productStoreId(), List.of());
            PriceSummary summary = summaries.getOrDefault(p.productStoreId(), new PriceSummary(false, null));
            return new ProductItemDto(p, StockTimelineService.lastRestock(own).orElse(null),
                    StockTimelineService.dailyStock(own, now), summary.lowest(), summary.monthAgo());
        }).toList();
    }

    private List<ProductItemDto> toItems(List<ProductResponseDto> products) {
        LocalDateTime now = LocalDateTime.now();
        List<Long> ids = products.stream().map(ProductResponseDto::productStoreId).toList();
        return toItems(products, stockTimelineService.findChanges(ids, now), priceTimelineService.summarize(products, now), now);
    }

    @Transactional(readOnly = true)
    public List<ProductItemDto> findByModel(TrackedModel model) {
        return toItems(productStoreRepository.findDtosByProductNameContaining(model.getSearchToken()).stream()
                .filter(product -> model.matches(product.productName()))
                .sorted(DISPLAY_ORDER)
                .toList());
    }

    /** 제품 하나와 같은 카드의 다른 판매처, 같은 모델의 다른 카드 (#249, #356). 체험 제품은 둘 다 넣지 않는다 */
    @Transactional(readOnly = true)
    public ProductDetailDto findDetail(Long productStoreId) {
        ProductResponseDto product = productStoreRepository.findDtoById(productStoreId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        ProductItemDto item = toItems(List.of(product)).get(0);
        List<ProductResponseDto> products = findRealProducts().stream().sorted(DISPLAY_ORDER).toList();
        List<ProductResponseDto> sellers = products.stream()
                .filter(p -> p.productId().equals(product.productId()) && !p.productStoreId().equals(productStoreId))
                .toList();
        return TrackedModel.fromProductName(product.productName())
                .map(model -> new ProductDetailDto(item, model.getSlug(), model.getDisplayName(), sellers, findOtherCards(products, model, product.productId())))
                .orElseGet(() -> new ProductDetailDto(item, null, null, sellers, List.of()));
    }

    /** products가 DISPLAY_ORDER로 정렬돼 있어, 카드마다 처음 나온 판매처가 그 카드의 값이다 */
    private static List<ProductResponseDto> findOtherCards(List<ProductResponseDto> products, TrackedModel model, Long productId) {
        Set<Long> seen = new HashSet<>(Set.of(productId));
        return products.stream()
                .filter(p -> model.matches(p.productName()) && seen.add(p.productId()))
                .limit(OTHER_CARDS_SIZE).toList();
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

        List<PricePoint> prices = priceTimelineService.findChangesSince(List.of(productStoreId), from)
                .getOrDefault(productStoreId, List.of()).stream()
                .map(change -> new PricePoint(change.recordedAt(), change.price())).toList();
        if (prices.isEmpty() && productStore.getCurrentPrice() != null) {
            prices = List.of(new PricePoint(from, productStore.getCurrentPrice()));
        }
        List<StockPoint> stocks = stockTimelineService.findChangesSince(List.of(productStoreId), from)
                .getOrDefault(productStoreId, List.of()).stream()
                .map(change -> new StockPoint(change.recordedAt(), change.inStock())).toList();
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
