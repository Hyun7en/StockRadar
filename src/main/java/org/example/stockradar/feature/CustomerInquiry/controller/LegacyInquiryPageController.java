package org.example.stockradar.feature.CustomerInquiry.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * 옛 고객문의·관리자 문의 화면 주소를 React 화면으로 넘긴다.
 * 남은 Thymeleaf 메뉴가 이 주소를 가리키므로 Thymeleaf를 지울 때(#68) 같이 지운다.
 */
@Controller
public class LegacyInquiryPageController {

    private final String frontendUrl;

    public LegacyInquiryPageController(@Value("${app.frontend-url}") String frontendUrl) {
        this.frontendUrl = frontendUrl;
    }

    @GetMapping("/customerInquiry/customerInquiry")
    public String inquiry() {
        return "redirect:" + frontendUrl + "/inquiry";
    }

    @GetMapping("/customerInquiryprocessing/customerInquiryprocessing")
    public String adminList() {
        return "redirect:" + frontendUrl + "/admin/inquiries";
    }

    @GetMapping("/customerInquiryprocessing/detail/{inquiryId}")
    public String adminDetail(@PathVariable Long inquiryId) {
        return "redirect:" + frontendUrl + "/admin/inquiries/" + inquiryId;
    }
}
