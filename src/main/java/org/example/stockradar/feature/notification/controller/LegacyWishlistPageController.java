package org.example.stockradar.feature.notification.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 옛 관심상품 화면 주소를 React 화면으로 넘긴다.
 * 남은 Thymeleaf 메뉴가 이 주소를 가리키므로 Thymeleaf를 지울 때(#68) 같이 지운다.
 */
@Controller
public class LegacyWishlistPageController {

    private final String frontendUrl;

    public LegacyWishlistPageController(@Value("${app.frontend-url}") String frontendUrl) {
        this.frontendUrl = frontendUrl;
    }

    @GetMapping("/notification/wishlist")
    public String wishlist() {
        return "redirect:" + frontendUrl + "/wishlist";
    }
}
