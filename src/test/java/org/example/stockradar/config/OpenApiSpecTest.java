package org.example.stockradar.config;

import org.example.stockradar.feature.inquiry.service.CustomerInquiryService;
import org.example.stockradar.feature.auth.accesslog.AdminAccessLogRepository;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.AccountRecoveryService;
import org.example.stockradar.feature.auth.service.AuthService;
import org.example.stockradar.feature.auth.service.CustomUserDetailsService;
import org.example.stockradar.feature.auth.service.EmailVerificationService;
import org.example.stockradar.feature.auth.service.MemberService;
import org.example.stockradar.feature.auth.service.MemberWithdrawalService;
import org.example.stockradar.feature.auth.service.PhoneVerificationService;
import org.example.stockradar.feature.auth.service.SocialLinkIntentStore;
import org.example.stockradar.feature.auth.service.SocialSignupService;
import org.example.stockradar.feature.auth.service.WithdrawalIdentityService;
import org.example.stockradar.feature.board.image.BoardImageService;
import org.example.stockradar.feature.board.service.BoardAdminService;
import org.example.stockradar.feature.board.service.BoardLikeService;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.feature.board.service.ReportService;
import org.example.stockradar.feature.inquiry.service.CustomerInquiryProcessingService;
import org.example.stockradar.feature.news.service.NewsService;
import org.example.stockradar.feature.notification.service.InterestProductService;
import org.example.stockradar.feature.notification.service.NotificationSettingService;
import org.example.stockradar.feature.product.service.ModelPriceTrendService;
import org.example.stockradar.feature.product.service.ProductQueryService;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.configuration.SpringDocPageableConfiguration;
import org.springdoc.core.configuration.SpringDocSecurityConfiguration;
import org.springdoc.core.configuration.SpringDocSortConfiguration;
import org.springdoc.core.configuration.SpringDocSpecPropertiesConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 프론트 API 타입의 원본이 되는 OpenAPI 스펙을 {@code frontend/openapi.json}에 쓴다 (#96).
 * DB·Redis·Kafka 없이 컨트롤러만 띄워(서비스는 mock) 운영 앱과 같은 {@code /v3/api-docs}를 만든다.
 * 백엔드 DTO를 바꿨으면 테스트를 돌린 뒤 {@code cd frontend && npm run gen:api}로 타입을 다시 만들고 둘 다 커밋한다.
 * CI는 커밋된 파일이 코드와 다르면 실패한다.
 * 컨트롤러에 새 의존성을 추가해 이 테스트가 "No qualifying bean"으로 실패하면 아래 mock 목록에 넣는다.
 */
@WebMvcTest(properties = {
        "springdoc.api-docs.enabled=true",
        "springdoc.paths-to-match=/api/**",            // application-local.yml과 같게: JSON API만
        "springdoc.writer-with-order-by-keys=true",    // 실행마다 같은 순서로 써서 diff가 생기지 않게
        "springdoc.writer-with-default-pretty-printer=true",
        // 소셜 로그인 설정 검증만 통과시키는 값 (실제 로그인은 하지 않는다)
        "spring.security.oauth2.client.registration.google.client-id=test",
        "spring.security.oauth2.client.registration.discord.client-id=test",
})
@AutoConfigureMockMvc(addFilters = false)
@ImportAutoConfiguration({
        SpringDocConfiguration.class,
        SpringDocConfigProperties.class,
        SpringDocWebMvcConfiguration.class,
        SpringDocSecurityConfiguration.class,
        SpringDocPageableConfiguration.class,
        SpringDocSortConfiguration.class,
        SpringDocSpecPropertiesConfiguration.class,
})
@Import(OpenApiConfig.class)
@MockitoBean(types = {
        AccountRecoveryService.class,
        AdminAccessLogRepository.class,
        AuthCookieManager.class,
        AuthService.class,
        BoardImageService.class,
        BoardAdminService.class,
        BoardLikeService.class,
        BoardService.class,
        CommentService.class,
        CustomUserDetailsService.class,
        CustomerInquiryProcessingService.class,
        CustomerInquiryService.class,
        EmailVerificationService.class,
        InterestProductService.class,
        MemberRepository.class,
        MemberService.class,
        MemberWithdrawalService.class,
        WithdrawalIdentityService.class,
        NewsService.class,
        NotificationSettingService.class,
        PhoneVerificationService.class,
        ProductQueryService.class, ModelPriceTrendService.class,
        ReportService.class,
        LoginSessionService.class,
        SocialLinkIntentStore.class,
        SocialSignupService.class,
})
class OpenApiSpecTest {

    static final Path SPEC = Path.of("frontend/openapi.json");

    @Autowired
    MockMvc mockMvc;

    @Test
    void OpenAPI_스펙을_frontend_openapi_json에_쓴다() throws Exception {
        String spec = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Files.writeString(SPEC, spec + "\n", StandardCharsets.UTF_8);
    }
}
