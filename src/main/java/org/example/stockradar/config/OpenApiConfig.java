package org.example.stockradar.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * API 문서 기본 정보 (#37). 문서는 local 프로필에서만 켜진다 (application-local.yml의 springdoc 설정).
 * 인증은 로그인 후 발급되는 ACCESS_TOKEN 쿠키를 쓰므로, 같은 브라우저에서 로그인한 뒤 "Try it out"을 쓰면 된다.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI stockRadarOpenApi() {
        return new OpenAPI().info(new Info()
                .title("StockRadar API")
                .version("v0")
                .description("""
                        PC 부품 판매처별 재고·가격 조회와 관심상품 알림 API.
                        모든 JSON 응답은 { success, data, message, errorCode } 형식이다 (ADR 0001).
                        인증이 필요한 API는 로그인 후 발급되는 ACCESS_TOKEN 쿠키로 인증한다."""));
    }
}
