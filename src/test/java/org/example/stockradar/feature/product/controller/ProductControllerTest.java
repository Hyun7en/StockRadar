package org.example.stockradar.feature.product.controller;

import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ProductHistoryDto;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.service.ProductQueryService;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProductControllerTest {

    private final ProductQueryService service = mock(ProductQueryService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ProductController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 모델별_API는_data에_목록을_담는다() throws Exception {
        given(service.findByModel(TrackedModel.RTX_5060_TI)).willReturn(List.of(
                new ProductResponseDto(7L, 3L, "지포스 RTX 5060 Ti", 1, 779_000L, LocalDateTime.now(), "https://x/7", "아이코다")));

        mockMvc.perform(get("/api/v1/products").param("model", "rtx5060ti"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].productStoreId").value(7))
                .andExpect(jsonPath("$.data[0].price").value(779000))
                .andExpect(jsonPath("$.data[0].storeName").value("아이코다"));
    }

    @Test
    void 판매_중인_상품이_없으면_빈_목록이다() throws Exception {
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
    void 모델_목록은_추적_모델을_slug와_이름으로_준다() throws Exception {
        mockMvc.perform(get("/api/v1/product-models"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(TrackedModel.values().length))
                .andExpect(jsonPath("$.data[0].slug").value("rtx3050"))
                .andExpect(jsonPath("$.data[0].displayName").value("RTX 3050"));
    }
}
