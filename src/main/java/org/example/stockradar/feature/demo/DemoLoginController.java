package org.example.stockradar.feature.demo;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.dto.ViewResponseDto;
import org.example.stockradar.feature.auth.service.AuthService.LoginResult;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** app.demo.enabled를 켠 서버에만 있다. 다른 서버에서는 404 */
@Tag(name = "체험", description = "예시 데이터로 운영하는 공개 서버에서만 열린다 (공개)")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@ConditionalOnProperty("app.demo.enabled")
public class DemoLoginController {

    private final DemoAccountService demoAccountService;
    private final AuthCookieManager authCookieManager;

    @Operation(summary = "체험 계정을 새로 만들어 로그인 (성공하면 인증 쿠키 발급)")
    @PostMapping("/demo-login")
    public ResponseEntity<ApiResponse<ViewResponseDto>> demoLogin(HttpServletRequest request, HttpServletResponse response) {
        LoginResult result = demoAccountService.login(request.getRemoteAddr());
        authCookieManager.addLoginCookie(response, result.sessionId(), false);
        return ResponseEntity.ok(ApiResponse.ok(ViewResponseDto.builder()
                .memberId(result.memberId()).role(result.role()).build()));
    }
}
