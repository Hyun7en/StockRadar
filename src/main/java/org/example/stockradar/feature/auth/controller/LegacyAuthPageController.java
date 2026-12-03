package org.example.stockradar.feature.auth.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 옛 로그인·회원가입·로그아웃 주소를 React 화면으로 넘긴다.
 * 남은 Thymeleaf 화면의 링크와, 로그인이 필요한 화면에서 Security가 보내는 /login을 받는다. Thymeleaf를 지울 때(#68) 같이 지운다.
 */
@Controller
public class LegacyAuthPageController {

    private final String frontendUrl;

    public LegacyAuthPageController(@Value("${app.frontend-url}") String frontendUrl) {
        this.frontendUrl = frontendUrl;
    }

    @GetMapping("/login")
    public String login() {
        return "redirect:" + frontendUrl + "/login";
    }

    @GetMapping("/auth/signUp")
    public String signup() {
        return "redirect:" + frontendUrl + "/signup";
    }

    /** 로그아웃은 POST /api/v1/auth/logout. React의 /logout 화면이 그 요청을 보낸다 */
    @GetMapping("/auth/logout")
    public String logout() {
        return "redirect:" + frontendUrl + "/logout";
    }

    @GetMapping("/profile")
    public String profile() {
        return "redirect:" + frontendUrl + "/profile";
    }

    @GetMapping({"/auth/idInquiry", "/idInquiry"})
    public String findId() {
        return "redirect:" + frontendUrl + "/find-id";
    }

    @GetMapping({"/password/pwInquiry", "/auth/pwInquiry"})
    public String passwordReset() {
        return "redirect:" + frontendUrl + "/password-reset";
    }

    /** 이미 보낸 재설정 메일의 옛 링크 */
    @GetMapping("/password/resetPwForm")
    public String passwordResetLink(@RequestParam String token) {
        return "redirect:" + frontendUrl + "/password-reset?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }
}
