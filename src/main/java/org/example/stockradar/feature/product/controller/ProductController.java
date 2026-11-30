package org.example.stockradar.feature.product.controller;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.example.stockradar.feature.product.service.ProductQueryService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.List;

/**
 * 모델별 상품 화면·API (기존 Rtx3050/Rtx3060Ti/Rtx4060Ti 컨트롤러 3개를 대체)
 */
@Controller
@RequestMapping("product")
@RequiredArgsConstructor
public class ProductController {

    private final ProductQueryService productQueryService;

    @GetMapping("gpu/{slug}")
    public String gpuPage(@PathVariable String slug, Model model) {
        TrackedModel trackedModel = findModel(slug);
        model.addAttribute("trackedModel", trackedModel);
        model.addAttribute("trackedModels", TrackedModel.values());
        return "product/gpu/model";
    }

    /** 판매 중인 상품이 없으면 빈 목록을 돌려준다 (화면에서 '판매 중인 상품 없음' 표시) */
    @ResponseBody
    @GetMapping("api/gpu/{slug}")
    public ResponseEntity<ApiResponse<List<ProductResponseDto>>> gpuProducts(@PathVariable String slug) {
        return ResponseEntity.ok(ApiResponse.ok(productQueryService.findByModel(findModel(slug))));
    }

    private TrackedModel findModel(String slug) {
        return TrackedModel.fromSlug(slug)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, "추적하지 않는 모델입니다: " + slug));
    }
}
