package org.example.stockradar.feature.notification.service;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** 화면 Thymeleaf를 지운 뒤에도 알림 메일 템플릿이 그려지고, 값은 HTML 이스케이프되는지 */
class EmailTemplateTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final EmailService emailService = new EmailService(mailSender, engine());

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
    void 목표가_알림_본문에는_가격만_있고_다른_알림_문구는_없다() {
        assertThat(emailService.generateEmailContent("targetPrice", "RTX 5070", "https://shop.test/p", "850,000원 (목표가 860,000원)"))
                .contains("관심 상품 목표가 도달 알림").contains("850,000원 (목표가 860,000원)")
                .doesNotContain("등록이 성공적으로").doesNotContain("현재 재고 상태");
    }

    @Test
    void 등록_완료_알림_본문() {
        assertThat(emailService.generateEmailContent("registration", "RTX 5070", "https://shop.test/p", ""))
                .contains("관심 상품 등록 완료");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "stockChange | 재고 있음 | [StockRadar] 재고 변경: RTX 5070 · 재고 있음",
            "targetPrice | 850,000원 (목표가 860,000원) | [StockRadar] 목표가 도달: RTX 5070 · 850,000원 (목표가 860,000원)",
            "registration | '' | [StockRadar] 관심 상품 등록: RTX 5070"})
    void 메일_제목에_알림_종류와_상품이_보인다(String type, String status, String subject) throws Exception {
        given(mailSender.createMimeMessage()).willReturn(new MimeMessage((Session) null));

        assertThat(emailService.sendEmailNotification("me@test.com", type, "RTX 5070", "https://shop.test/p", status)).isTrue();

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(sent.capture());
        assertThat(sent.getValue().getSubject()).isEqualTo(subject);
    }
}
