package org.example.stockradar.feature.product.rtx3060Ti.controller;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.rtx3060Ti.service.Rtx3060TiService;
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
public class Rtx3060Ticontroller {

    private final Rtx3060TiService rtx3060TiService;

    @GetMapping("gpu/rtx3060Ti")
    public String rtx3060Ti() {
        return "product/gpu/rtx3060Ti";
    }

    @GetMapping("api/gpu/rtx3060Ti")
    public ResponseEntity<ApiResponse<List<ProductResponseDto>>> gpuRtx3060TiApi() {
        List<ProductResponseDto> products = rtx3060TiService.getRtx3060TiInfo();
        if (products.isEmpty()) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
        }
        return ResponseEntity.ok(ApiResponse.ok(products));
    }
}
