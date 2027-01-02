package org.example.stockradar.feature.product.controller;

import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ModelCardDto;
import org.example.stockradar.feature.product.dto.ModelPriceTrendDto;
import org.example.stockradar.feature.product.dto.ProductDetailDto;
import org.example.stockradar.feature.product.dto.ProductHistoryDto;
import org.example.stockradar.feature.product.dto.ProductModelDto;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.dto.RestockBoardDto;
import org.example.stockradar.feature.product.dto.ProductItemDto;
import org.example.stockradar.feature.product.service.ModelPriceTrendService;
import org.example.stockradar.feature.product.service.ProductQueryService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProductControllerTest {

    private final ProductQueryService service = mock(ProductQueryService.class);
    private final ModelPriceTrendService trendService = mock(ModelPriceTrendService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ProductController(service, trendService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 모델별_API는_data에_목록을_담는다() throws Exception {
        given(service.findByModel(TrackedModel.RTX_5060_TI)).willReturn(List.of(
                new ProductItemDto(new ProductResponseDto(7L, 3L, "지포스 RTX 5060 Ti", 1, 779_000L, LocalDateTime.now(), "https://x/7", "아이코다"),
                        null, List.of(0, 100), true, 799_000L)));

        mockMvc.perform(get("/api/v1/products").param("model", "rtx5060ti"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].product.productStoreId").value(7))
                .andExpect(jsonPath("$.data[0].product.price").value(779000))
                .andExpect(jsonPath("$.data[0].product.storeName").value("아이코다"))
                .andExpect(jsonPath("$.data[0].dailyStock[1]").value(100))
                .andExpect(jsonPath("$.data[0].lowestIn90Days").value(true))
                .andExpect(jsonPath("$.data[0].priceMonthAgo").value(799000));
    }

    @Test
    void 판매_중인_제품이_없으면_빈_목록이다() throws Exception {
        given(service.findByModel(TrackedModel.RTX_5070)).willReturn(List.of());

        mockMvc.perform(get("/api/v1/products").param("model", "rtx5070"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void 추적하지_않는_모델은_404() throws Exception {
        mockMvc.perform(get("/api/v1/products").param("model", "rtx4060ti"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.PRODUCT_NOT_FOUND.getErrorCode()));
    }

    @Test
    void model_파라미터가_없으면_500이_아니라_400() throws Exception {
        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()));
    }

    @Test
    void 상세는_모델과_다른_판매처와_다른_카드를_함께_준다() throws Exception {
        ProductResponseDto product = new ProductResponseDto(7L, 3L, "지포스 RTX 5070", 1, 912_000L, LocalDateTime.now(), "https://x/7", "예시몰 A");
        ProductResponseDto other = new ProductResponseDto(8L, 4L, "지포스 RTX 5070 B", 0, 950_000L, LocalDateTime.now(), "https://x/8", "예시몰 B");
        ProductResponseDto seller = new ProductResponseDto(10L, 3L, "지포스 RTX 5070", 1, 930_000L, LocalDateTime.now(), "https://x/10", "예시몰 C");
        given(service.findDetail(7L)).willReturn(new ProductDetailDto(new ProductItemDto(product, null, List.of(100), true, null),
                "rtx5070", "RTX 5070", List.of(seller), List.of(other)));
        given(service.findDetail(9L)).willThrow(new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));

        mockMvc.perform(get("/api/v1/product-stores/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.item.product.productStoreId").value(7))
                .andExpect(jsonPath("$.data.modelSlug").value("rtx5070"))
                .andExpect(jsonPath("$.data.sellers[0].productStoreId").value(10))
                .andExpect(jsonPath("$.data.others[0].productStoreId").value(8));
        mockMvc.perform(get("/api/v1/product-stores/9"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.PRODUCT_NOT_FOUND.getErrorCode()));
    }

    @Test
    void 가격_재고_변화는_기간을_안_주면_30일이다() throws Exception {
        LocalDateTime to = LocalDateTime.of(2026, 12, 19, 9, 0);
        given(service.findHistory(7L, 30)).willReturn(new ProductHistoryDto(to.minusDays(30), to,
                List.of(new ProductHistoryDto.PricePoint(to.minusDays(3), 779_000L)),
                List.of(new ProductHistoryDto.StockPoint(to.minusDays(1), false))));

        mockMvc.perform(get("/api/v1/product-stores/7/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.prices[0].price").value(779000))
                .andExpect(jsonPath("$.data.stocks[0].inStock").value(false));
    }

    @Test
    void 모델_목록은_slug와_이름_제품_수_재고_수_최저가를_준다() throws Exception {
        given(service.findModels()).willReturn(List.of(
                ProductModelDto.of(TrackedModel.RTX_3050, 0, 0, null), ProductModelDto.of(TrackedModel.RTX_5060, 4, 2, 450_000L)));

        mockMvc.perform(get("/api/v1/product-models"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].slug").value("rtx3050"))
                .andExpect(jsonPath("$.data[0].displayName").value("RTX 3050"))
                .andExpect(jsonPath("$.data[0].productCount").value(0))
                .andExpect(jsonPath("$.data[1].productCount").value(4))
                .andExpect(jsonPath("$.data[1].inStockCount").value(2))
                .andExpect(jsonPath("$.data[1].lowestPrice").value(450000));
    }

    @Test
    void 카드_목록은_사양과_재고를_주고_품절이면_최저가가_null이다() throws Exception {
        given(service.findCards()).willReturn(List.of(
                ModelCardDto.of(TrackedModel.RTX_5060_TI, TrackedModel.RTX_5060_TI.getSpecs().get(1), 3, 0, null)));

        mockMvc.perform(get("/api/v1/product-models/cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].slug").value("rtx5060ti"))
                .andExpect(jsonPath("$.data[0].name").value("RTX 5060 Ti 16GB"))
                .andExpect(jsonPath("$.data[0].memoryGb").value(16))
                .andExpect(jsonPath("$.data[0].powerWatts").value(180))
                .andExpect(jsonPath("$.data[0].recommendedPsuWatts").value(600))
                .andExpect(jsonPath("$.data[0].productCount").value(3))
                .andExpect(jsonPath("$.data[0].lowestPrice").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void 시세는_재고가_없던_날을_null로_준다() throws Exception {
        given(trendService.findTrends()).willReturn(List.of(
                new ModelPriceTrendDto("rtx5070", null, 910_000L, 950_000L, Arrays.asList(null, 950_000L, 910_000L))));

        mockMvc.perform(get("/api/v1/product-models/price-trends"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].slug").value("rtx5070"))
                .andExpect(jsonPath("$.data[0].lowestPrice").value(910000))
                .andExpect(jsonPath("$.data[0].dailyLowestPrices[0]").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data[0].dailyLowestPrices[2]").value(910000));
    }

    @Test
    void 재입고_목록은_기록_전인_날을_null로_준다() throws Exception {
        LocalDateTime restockedAt = LocalDateTime.of(2026, 12, 23, 9, 0);
        ProductResponseDto product = new ProductResponseDto(7L, 3L, "지포스 RTX 5070", 1, 912_000L, LocalDateTime.now(), "https://x/7", "예시몰 A");
        given(service.findRestocks()).willReturn(new RestockBoardDto(
                List.of(new ProductItemDto(product, restockedAt, Arrays.asList(null, 0, 25), false, null)), List.of()));

        mockMvc.perform(get("/api/v1/restocks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.restocks[0].product.productStoreId").value(7))
                .andExpect(jsonPath("$.data.restocks[0].restockedAt").value("2026-12-23T09:00:00"))
                .andExpect(jsonPath("$.data.restocks[0].dailyStock[0]").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.restocks[0].dailyStock[2]").value(25))
                .andExpect(jsonPath("$.data.available").isEmpty());
    }
}
