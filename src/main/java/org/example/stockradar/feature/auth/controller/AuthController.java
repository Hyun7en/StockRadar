package org.example.stockradar.feature.auth.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;

/** 아이디 찾기 폼. 로그인·회원가입·SMS 인증은 AuthApiController·MemberApiController로 옮겼고, 이것도 #66에서 옮긴다 */
@Controller
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final MemberRepository memberRepository;
    private final RedisRateLimiter rateLimiter;

    @PostMapping("/findIdByPhone")
    public String findIdByPhone(@RequestParam("phone") String phone, HttpServletRequest request, Model model) {
        if (!rateLimiter.tryAcquire("FIND_ID:" + request.getRemoteAddr(), 10, Duration.ofMinutes(10))) {
            model.addAttribute("error", "요청이 너무 많습니다. 잠시 후 다시 시도해주세요.");
            return "auth/idInquiry";
        }

        List<Member> members = memberRepository.findAllByMemberPhone(phone);
        if (members.isEmpty()) {
            model.addAttribute("error", "해당 번호로 등록된 아이디(이메일)가 없습니다.");
        } else {
            // 엔티티 대신 마스킹된 아이디만 전달
            model.addAttribute("foundMembers", members.stream().map(m -> maskId(m.getMemberId())).toList());
        }
        return "auth/idInquiry";
    }

    // abcdef@gmail.com → ab****@gmail.com
    private static String maskId(String memberId) {
        int at = memberId.indexOf('@');
        String local = at >= 0 ? memberId.substring(0, at) : memberId;
        String domain = at >= 0 ? memberId.substring(at) : "";
        int visible = Math.min(2, local.length());
        return local.substring(0, visible) + "****" + domain;
    }
}
