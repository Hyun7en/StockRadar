package org.example.stockradar.feature.product.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ProductHistoryDto;
import org.example.stockradar.feature.product.dto.ProductModelDto;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.dto.RestockBoardDto;
import org.example.stockradar.feature.product.service.ProductQueryService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 상품 API. 화면은 React(frontend/)에 있다 (ADR 0010) */
@Tag(name = "상품", description = "추적 모델과 판매처별 재고·가격 (공개)")
@RestController
@RequiredArgsConstructor
public class ProductController {

    private final ProductQueryService productQueryService;

    /** 추적 중인 모델 목록 (ADR 0006) */
    @Operation(summary = "추적 중인 모델 목록과 지금 재고 수·최저가")
    @GetMapping("/api/v1/product-models")
    public ResponseEntity<ApiResponse<List<ProductModelDto>>> productModels() {
        return ResponseEntity.ok(ApiResponse.ok(productQueryService.findModels()));
    }

    @Operation(summary = "최근 14일에 다시 들어온 상품", description = "최대 10개. 하나도 없으면 available에 지금 살 수 있는 상품을 준다")
    @GetMapping("/api/v1/restocks")
    public ResponseEntity<ApiResponse<RestockBoardDto>> restocks() {
        return ResponseEntity.ok(ApiResponse.ok(productQueryService.findRestocks()));
    }

    /** 판매 중인 상품이 없으면 빈 목록을 돌려준다 (화면에서 '판매 중인 상품 없음' 표시) */
    @Operation(summary = "모델별 판매처 재고·가격")
    @GetMapping("/api/v1/products")
    public ResponseEntity<ApiResponse<List<ProductResponseDto>>> gpuProducts(@RequestParam("model") String slug) {
        TrackedModel model = TrackedModel.fromSlug(slug)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, "추적하지 않는 모델입니다: " + slug));
        return ResponseEntity.ok(ApiResponse.ok(productQueryService.findByModel(model)));
    }

    @Operation(summary = "판매처 상품의 가격·재고 변화", description = "최근 days일(1~365). 바뀐 시점만 오래된 순으로 준다")
    @GetMapping("/api/v1/product-stores/{productStoreId}/history")
    public ResponseEntity<ApiResponse<ProductHistoryDto>> history(@PathVariable Long productStoreId,
                                                                  @RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok(ApiResponse.ok(productQueryService.findHistory(productStoreId, days)));
    }
}
