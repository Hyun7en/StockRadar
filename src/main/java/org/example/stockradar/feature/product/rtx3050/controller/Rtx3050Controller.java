package org.example.stockradar.feature.product.rtx3050.controller;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.service.ProductALLServiceWithCache;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;

@Controller
@RequestMapping("product")
@RequiredArgsConstructor
public class Rtx3050Controller {

    private final ProductALLServiceWithCache productALLServiceWithCache;

    @GetMapping("gpu/rtx3050")
    public String rtx3050() {
        return "product/gpu/rtx3050";
    }

    @GetMapping("api/gpu/rtx3050")
    public ResponseEntity<ApiResponse<List<ProductResponseDto>>> gpuRtx3050CachedAllApi() {
        List<ProductResponseDto> products = productALLServiceWithCache.getProductsByKeyword("rtx 3050");
        if (products.isEmpty()) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
        }
        return ResponseEntity.ok(ApiResponse.ok(products));
    }
}
