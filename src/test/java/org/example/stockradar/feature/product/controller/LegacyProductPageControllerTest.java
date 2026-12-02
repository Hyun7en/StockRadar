package org.example.stockradar.feature.product.controller;

import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LegacyProductPageControllerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new LegacyProductPageController("http://front.test"))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 카테고리는_React_상품_목록으로_넘긴다() throws Exception {
        mockMvc.perform(get("/product/productCategory"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("http://front.test/products"));
    }

    @Test
    void 모델_화면은_React_모델_화면으로_넘긴다() throws Exception {
        mockMvc.perform(get("/product/gpu/RTX5060TI"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("http://front.test/products/rtx5060ti"));
    }

    @Test
    void 모르는_모델은_넘기지_않고_404() throws Exception {
        mockMvc.perform(get("/product/gpu/evil.example"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.PRODUCT_NOT_FOUND.getErrorCode()));
    }
}
