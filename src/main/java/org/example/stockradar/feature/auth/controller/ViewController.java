package org.example.stockradar.feature.auth.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class ViewController {

    // 메인 페이지
    @GetMapping("/main")
    public String main() {
        return "/main";
    }
}
