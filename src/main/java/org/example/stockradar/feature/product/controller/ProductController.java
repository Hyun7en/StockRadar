package org.example.stockradar.feature.product.controller;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ProductModelDto;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.service.ProductQueryService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

/** 상품 API. 화면은 React(frontend/)에 있다 (ADR 0010) */
@RestController
@RequiredArgsConstructor
public class ProductController {

    private final ProductQueryService productQueryService;

    /** 추적 중인 모델 목록 (ADR 0006) */
    @GetMapping("/api/v1/product-models")
    public ResponseEntity<ApiResponse<List<ProductModelDto>>> productModels() {
        return ResponseEntity.ok(ApiResponse.ok(Arrays.stream(TrackedModel.values()).map(ProductModelDto::from).toList()));
    }

    /** 판매 중인 상품이 없으면 빈 목록을 돌려준다 (화면에서 '판매 중인 상품 없음' 표시) */
    @GetMapping("/api/v1/products")
    public ResponseEntity<ApiResponse<List<ProductResponseDto>>> gpuProducts(@RequestParam("model") String slug) {
        TrackedModel model = TrackedModel.fromSlug(slug)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, "추적하지 않는 모델입니다: " + slug));
        return ResponseEntity.ok(ApiResponse.ok(productQueryService.findByModel(model)));
    }
}
