package org.example.stockradar.config;

import org.example.stockradar.feature.auth.session.SessionAuthenticationFilter;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.auth.service.OAuth2LoginFailureHandler;
import org.example.stockradar.feature.auth.service.OAuth2LoginSuccessHandler;
import org.example.stockradar.feature.auth.service.RememberLoginRequestResolver;
import org.example.stockradar.feature.auth.service.RoutingOAuth2UserService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.example.stockradar.global.security.StrictBCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomUserDetailsService customUserDetailsService;
    private final SessionAuthenticationFilter sessionAuthenticationFilter;
    private final RoutingOAuth2UserService routingOAuth2UserService;
    private final RememberLoginRequestResolver rememberLoginRequestResolver;
    private final OAuth2LoginSuccessHandler oAuth2LoginSuccessHandler;
    private final OAuth2LoginFailureHandler oAuth2LoginFailureHandler;

    /** React 화면 주소 (app.frontend-url) */
    @Value("${app.frontend-url}")
    private String frontendUrl;

    // 비밀번호 암호화 (72바이트 초과 입력은 틀린 것으로 본다, #81)
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new StrictBCryptPasswordEncoder();
    }

    // AuthenticationManager (필요 시)
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                // 응답에 회원별 데이터와 로그인 쿠키가 실릴 수 있어, 캐시 금지 헤더(no-store)는 기본값 그대로 둔다 (ADR 0019)
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())     // 프레임 옵션 유지
                )

                // .authenticationManager(authenticationManager)

                // CSRF 토큰은 사용하지 않음: 인증 쿠키를 SameSite=Lax로 발급해 교차 사이트 POST에 쿠키가 실리지 않도록 함
                // 화면은 React(frontend/)가 맡고 백엔드는 JSON API와 OAuth2 로그인만 둔다 (ADR 0010)
                .authorizeHttpRequests(auth -> auth
                        // 아래의 /api/v1/auth/** 공개보다 먼저 본다: 누구의 로그인을 끊을지 알아야 한다 (#363)
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout-all").authenticated()
                        .requestMatchers(
                                "/error",
                                // API 문서 (local에서만 켜짐, prod에서는 경로 자체가 없음)
                                "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**",
                                // 로그인 여부 확인(비로그인은 GUEST)·로그인·SMS 인증·아이디 찾기·비밀번호 재설정
                                "/api/v1/auth/**"
                        ).permitAll()
                        // 회원가입
                        .requestMatchers(HttpMethod.POST, "/api/v1/members").permitAll()
                        // 제품·게시판·댓글·뉴스 조회는 공개. 사진은 지우지 않은 글에 붙은 것만 서비스가 내준다 (#275)
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/products", "/api/v1/product-models", "/api/v1/product-models/cards", "/api/v1/product-models/price-trends",
                                "/api/v1/restocks",
                                "/api/v1/product-stores/*", "/api/v1/product-stores/*/history",
                                "/api/v1/boards", "/api/v1/boards/*", "/api/v1/boards/*/comments",
                                "/api/v1/news", "/api/v1/images/*", "/api/v1/images/*/small"
                        ).permitAll()
                        // 글·댓글 쓰기와 신고는 비회원도 한다. 회원인지 비회원인지, 누가 고칠 수 있는지는 서비스가 정한다 (#215, ADR 0023)
                        .requestMatchers(HttpMethod.POST, "/api/v1/boards", "/api/v1/boards/*/comments",
                                "/api/v1/boards/*/password-check", "/api/v1/comments/*/password-check",
                                "/api/v1/boards/*/reports", "/api/v1/comments/*/reports").permitAll()
                        .requestMatchers(HttpMethod.PUT, "/api/v1/boards/*", "/api/v1/comments/*").permitAll()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/boards/*", "/api/v1/comments/*").permitAll()
                        // 관리자 전용
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )

                // 로그인 화면으로 보낼 백엔드 화면이 없으므로 인증이 없으면 401 (ADR 0008).
                // 세션을 확인하지 못한 것이면 503. 화면이 로그아웃으로 다루지 않고 다시 시도하게 한다 (ADR 0019)
                .exceptionHandling(ex -> ex.authenticationEntryPoint((request, response, e) -> response.setStatus(
                        request.getAttribute(SessionAuthenticationFilter.SESSION_UNKNOWN) != null
                                ? HttpServletResponse.SC_SERVICE_UNAVAILABLE : HttpServletResponse.SC_UNAUTHORIZED)))

                // 시작: /oauth2/authorization/{id}, 콜백: /login/oauth2/code/{id} (필터가 처리해 위 인가 규칙과 무관)
                .oauth2Login(oauth2 -> oauth2
                        // 로그인 화면은 React. 지정해 두면 Spring 기본 로그인 화면(/login)을 만들지 않는다
                        .loginPage(frontendUrl + "/login")
                        .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(rememberLoginRequestResolver))
                        .userInfoEndpoint(userInfo -> userInfo.userService(routingOAuth2UserService))
                        .successHandler(oAuth2LoginSuccessHandler)
                        .failureHandler(oAuth2LoginFailureHandler)
                )

                .addFilterBefore(sessionAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}