package org.example.stockradar.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * API 문서 기본 정보 (#37, #89). 문서는 local 프로필에서만 켜진다 (application-local.yml의 springdoc 설정).
 * 인증은 로그인 후 발급되는 ACCESS_TOKEN 쿠키를 쓰므로, 같은 브라우저에서 로그인한 뒤 "Try it out"을 쓰면 된다.
 * 로그인이 필요한 API에는 컨트롤러에서 {@code @SecurityRequirement(name = COOKIE_AUTH)}를 단다 (SecurityConfig 규칙과 맞춘다).
 */
@Configuration
public class OpenApiConfig {

    public static final String COOKIE_AUTH = "cookieAuth";
    private static final String ERROR_SCHEMA = "ErrorResponse";

    @Bean
    public OpenAPI stockRadarOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("StockRadar API")
                        .version("v0")
                        .description("""
                                PC 부품 판매처별 재고·가격 조회와 관심상품 알림 API.
                                모든 JSON 응답은 { success, data, message, errorCode } 형식이다 (ADR 0001).
                                자물쇠 표시가 있는 API는 로그인 후 발급되는 ACCESS_TOKEN 쿠키로 인증한다. 없으면 401."""))
                .components(new Components()
                        .addSecuritySchemes(COOKIE_AUTH, new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("ACCESS_TOKEN")
                                .description("POST /api/v1/auth/login이 발급하는 HttpOnly 쿠키")));
    }

    /** 실패는 모두 GlobalExceptionHandler가 같은 형식으로 만든다. 상태 코드별로 쓰지 않고 4XX·5XX 한 줄씩 붙인다 */
    @Bean
    public OpenApiCustomizer errorResponses() {
        return openApi -> {
            // 스키마는 컨트롤러에서 만들어진 것으로 다시 채워지므로 여기(문서 생성 마지막)에서 넣는다
            openApi.getComponents().addSchemas(ERROR_SCHEMA, errorSchema());
            openApi.getPaths().values().forEach(path -> path.readOperations().forEach(op -> {
                op.getResponses().addApiResponse("4XX", errorResponse("요청 오류 (입력 400, 인증 401, 권한 403, 없음 404, 중복 409, 횟수 초과 429)"));
                op.getResponses().addApiResponse("5XX", errorResponse("서버·외부 발송 오류"));
            }));
        };
    }

    private static ApiResponse errorResponse(String description) {
        return new ApiResponse().description(description).content(new Content().addMediaType("application/json",
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + ERROR_SCHEMA))));
    }

    @SuppressWarnings("rawtypes")
    private static Schema errorSchema() {
        return new ObjectSchema()
                .addProperty("success", new BooleanSchema().example(false))
                .addProperty("data", new ObjectSchema().nullable(true).example(null))
                .addProperty("message", new StringSchema().example("입력 값이 유효하지 않습니다."))
                .addProperty("errorCode", new StringSchema().example("ERR-001"));
    }
}
