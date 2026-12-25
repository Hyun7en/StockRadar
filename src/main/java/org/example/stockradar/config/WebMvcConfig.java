package org.example.stockradar.config;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.accesslog.AdminAccessLogInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AdminAccessLogInterceptor adminAccessLogInterceptor;

    /** SecurityConfig에서 ADMIN만 들어오는 주소와 같다. 여기 새로 만드는 API도 저절로 기록된다 (ADR 0030) */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminAccessLogInterceptor).addPathPatterns("/api/v1/admin/**");
    }
}
