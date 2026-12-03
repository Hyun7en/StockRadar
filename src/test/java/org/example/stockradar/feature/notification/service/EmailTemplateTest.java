package org.example.stockradar.feature.notification.service;

import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** 화면 Thymeleaf를 지운 뒤에도 알림 메일 템플릿이 그려지고, 값은 HTML 이스케이프되는지 */
class EmailTemplateTest {

    private final EmailService emailService = new EmailService(mock(JavaMailSender.class), engine());

    private static SpringTemplateEngine engine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    @Test
    void 재고_변경_알림_본문() {
        String html = emailService.generateEmailContent("stockChange", "RTX <5070>", "https://shop.test/p?a=1&b=2", "재고 있음");

        assertThat(html).contains("관심 상품 재고 상태 변경 알림")
                .contains("RTX &lt;5070&gt;")
                .doesNotContain("RTX <5070>")
                .contains("재고 있음")
                .contains("https://shop.test/p?a=1&amp;b=2");
    }

    @Test
    void 등록_완료_알림_본문() {
        assertThat(emailService.generateEmailContent("registration", "RTX 5070", "https://shop.test/p", ""))
                .contains("관심 상품 등록 완료");
    }
}
