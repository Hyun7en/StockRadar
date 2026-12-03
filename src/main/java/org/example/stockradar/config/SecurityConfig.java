package org.example.stockradar.config;

import org.example.stockradar.feature.auth.jwt.JwtAuthenticationFilter;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.auth.service.OAuth2LoginFailureHandler;
import org.example.stockradar.feature.auth.service.OAuth2LoginSuccessHandler;
import org.example.stockradar.feature.auth.service.RoutingOAuth2UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.*;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomUserDetailsService customUserDetailsService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RoutingOAuth2UserService routingOAuth2UserService;
    private final OAuth2LoginSuccessHandler oAuth2LoginSuccessHandler;
    private final OAuth2LoginFailureHandler oAuth2LoginFailureHandler;

    // 비밀번호 암호화
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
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

                .headers(headers -> headers
                        .cacheControl(cache -> cache.disable())  // 기본 캐시 제어 헤더 비활성화
                        .frameOptions(frame -> frame.deny())     // 프레임 옵션 유지
                )

                // .authenticationManager(authenticationManager)

                // CSRF 토큰은 사용하지 않음: 인증 쿠키를 SameSite=Lax로 발급해 교차 사이트 POST에 쿠키가 실리지 않도록 함
                .authorizeHttpRequests(auth -> auth
                        // 공개 페이지 / 정적 리소스
                        .requestMatchers(
                                "/", "/error", "/main", "/login", "/signup", "/idInquiry",
                                "/auth/**", "/password/**",
                                "/css/**", "/js/**", "/images/**", "/assets/**", "/ajax/**",
                                "/common/**", "/product/**",
                                // 옛 화면 주소: React로 리다이렉트만 한다. 로그인·권한 확인은 React 화면과 API가 한다 (#68에서 제거)
                                "/profile", "/notification/wishlist", "/customerInquiry/**", "/customerInquiryprocessing/**",
                                // API 문서 (local에서만 켜짐, prod에서는 경로 자체가 없음)
                                "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**",
                                // JSON API 중 공개: 로그인 여부 확인(비로그인은 GUEST), 토큰 갱신
                                "/api/v1/auth/**"
                        ).permitAll()
                        // 회원가입
                        .requestMatchers(HttpMethod.POST, "/api/v1/members").permitAll()
                        // 게시판/댓글은 조회만 공개, 작성·수정·삭제는 로그인 필요
                        .requestMatchers(HttpMethod.GET,
                                "/board/list", "/board/detail",
                                "/api/v1/products", "/api/v1/product-models",
                                "/api/v1/boards", "/api/v1/boards/*", "/api/v1/boards/*/comments"
                        ).permitAll()
                        // 관리자 전용
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )

                // JSON API(/api/**)는 로그인 페이지 리다이렉트 대신 401 반환 (ADR 0008)
                .exceptionHandling(ex -> ex
                        .defaultAuthenticationEntryPointFor(
                                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                                new AntPathRequestMatcher("/api/**"))
                )

                .oauth2Login(oauth2 -> oauth2

                        .loginPage("/login") // React 로그인 화면으로 리다이렉트 (LegacyAuthPageController)
                        .userInfoEndpoint(userInfo -> userInfo.userService(routingOAuth2UserService))
                        .successHandler(oAuth2LoginSuccessHandler)
                        .failureHandler(oAuth2LoginFailureHandler)
                )

                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}