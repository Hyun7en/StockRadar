package org.example.stockradar.feature.auth.accesslog;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.LocalDateTime;

/**
 * 관리자 API를 처리하기 전에 접속기록을 남긴다 (#283, ADR 0030). 걸리는 주소는 WebMvcConfig가 정한다.
 * 저장하지 못하면 예외가 그대로 나가 요청도 실패한다. 기록 없이 개인정보를 보여 주지 않는다.
 * 관리자가 아닌 요청은 보안 필터가 먼저 막아 여기까지 오지 않는다
 */
@Component
@RequiredArgsConstructor
public class AdminAccessLogInterceptor implements HandlerInterceptor {

    private final AdminAccessLogRepository adminAccessLogRepository;
    private final MemberRepository memberRepository;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Long memberCode = memberRepository.findByMemberId(request.getRemoteUser()).getMemberCode();
        String query = request.getQueryString();
        String path = query == null ? request.getRequestURI() : request.getRequestURI() + "?" + query;
        adminAccessLogRepository.save(
                new AdminAccessLog(memberCode, LocalDateTime.now(), request.getRemoteAddr(), request.getMethod(), path));
        return true;
    }
}
