package org.example.stockradar.feature.product.rtx4060Ti.controller;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.rtx4060Ti.service.Rtx4060TiAllCacheServiceV3CompletableFuture;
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
public class Rtx4060Ticontroller {

    private final Rtx4060TiAllCacheServiceV3CompletableFuture rtx4060TiAllCacheServiceV3CompletableFuture;

    @GetMapping("gpu/rtx4060Ti")
    public String rtx4060Ti() {
        return "product/gpu/rtx4060Ti";
    }

    @GetMapping("api/gpu/rtx4060Ti")
    public ResponseEntity<ApiResponse<List<ProductResponseDto>>> getRtx4060Ti() {
        List<ProductResponseDto> products = rtx4060TiAllCacheServiceV3CompletableFuture.getRtx4060TiInfo();
        if (products.isEmpty()) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
        }
        return ResponseEntity.ok(ApiResponse.ok(products));
    }
}
