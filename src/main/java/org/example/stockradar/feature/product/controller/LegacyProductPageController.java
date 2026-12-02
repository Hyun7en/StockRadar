package org.example.stockradar.feature.product.controller;

import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 옛 상품 화면 주소를 React 화면으로 넘긴다.
 * 아직 Thymeleaf로 남은 메인·메뉴가 이 주소를 가리키므로 Thymeleaf를 모두 지울 때(#68) 같이 지운다.
 */
@Controller
public class LegacyProductPageController {

    private final String frontendUrl;

    public LegacyProductPageController(@Value("${app.frontend-url}") String frontendUrl) {
        this.frontendUrl = frontendUrl;
    }

    @GetMapping("/product/productCategory")
    public String category() {
        return "redirect:" + frontendUrl + "/products";
    }

    @GetMapping("/product/gpu/{slug}")
    public String model(@PathVariable String slug) {
        // 아는 모델만 넘긴다 (임의 값을 주소에 싣지 않도록)
        TrackedModel model = TrackedModel.fromSlug(slug)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, "추적하지 않는 모델입니다: " + slug));
        return "redirect:" + UriComponentsBuilder.fromUriString(frontendUrl)
                .path("/products/{slug}").buildAndExpand(model.getSlug()).toUriString();
    }
}
