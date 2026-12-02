package org.example.stockradar.feature.auth.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class ViewController {

    // 로그인 폼
    @GetMapping("/login")
    public String loginForm() {
        return "auth/signIn"; // login.html (Thymeleaf)
    }

    // 회원가입 폼
    @GetMapping("auth/signUp")
    public String signupForm() {
        return "auth/signUp"; // signup.html
    }

    // 메인 페이지
    @GetMapping("/main")
    public String main() {
        return "/main";
    }




    // 아이디 찾기 폼
    @GetMapping("auth/idInquiry")
    public String idInquiryForm() {
        return "auth/idInquiry"; // idInquiry.html
    }

    @GetMapping("auth/pwInquiry")
    public String redirectPwInquiry() {
        return "redirect:/password/pwInquiry";
    }

}
