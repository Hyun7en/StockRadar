package org.example.stockradar.feature.notification.service;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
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
    private final NotificationMailService notificationMailService = new NotificationMailService(mailSender, engine());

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
        String html = notificationMailService.generateEmailContent(NotificationType.STOCK_CHANGE, "RTX <5070>", "https://shop.test/p?a=1&b=2", "재고 있음");

        assertThat(html).contains("관심 제품 재고 상태 변경 알림")
                .contains("RTX &lt;5070&gt;")
                .doesNotContain("RTX <5070>")
                .contains("재고 있음")
                .contains("https://shop.test/p?a=1&amp;b=2");
    }

    @Test
    void 목표가_알림_본문에는_가격만_있고_다른_알림_문구는_없다() {
        assertThat(notificationMailService.generateEmailContent(NotificationType.TARGET_PRICE, "RTX 5070", "https://shop.test/p", "850,000원 (목표가 860,000원)"))
                .contains("관심 제품 목표가 도달 알림").contains("850,000원 (목표가 860,000원)")
                .doesNotContain("등록이 성공적으로").doesNotContain("현재 재고 상태");
    }

    @Test
    void 목표가_이하로_다시_들어온_알림_본문에는_재입고와_가격이_함께_있다() {
        assertThat(notificationMailService.generateEmailContent(NotificationType.RESTOCK_AT_TARGET, "RTX 5070", "https://shop.test/p", "850,000원 (목표가 860,000원)"))
                .contains("목표가 이하로 다시 들어왔습니다").contains("850,000원 (목표가 860,000원)")
                .doesNotContain("목표가 도달 알림").doesNotContain("현재 재고 상태");
    }

    @Test
    void 등록_완료_알림_본문() {
        assertThat(notificationMailService.generateEmailContent(NotificationType.REGISTRATION, "RTX 5070", "https://shop.test/p", ""))
                .contains("관심 제품 등록 완료").contains("등록이 성공적으로")
                .doesNotContain("재고 상태").doesNotContain("현재 가격");
    }

    /** 유형을 늘리고 템플릿을 고치지 않으면 빈 메일이 나가므로 여기서 실패하게 한다 (#309) */
    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void 모든_유형은_제목과_본문을_하나씩만_갖는다(NotificationType type) {
        String html = notificationMailService.generateEmailContent(type, "RTX 5070", "https://shop.test/p", "재고 있음");

        assertThat(html).containsOnlyOnce("class=\"header\"").containsOnlyOnce("안녕하세요,").containsOnlyOnce("RTX 5070");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "STOCK_CHANGE | 재고 있음 | [StockRadar] 재고 변경: RTX 5070 · 재고 있음",
            "TARGET_PRICE | 850,000원 (목표가 860,000원) | [StockRadar] 목표가 도달: RTX 5070 · 850,000원 (목표가 860,000원)",
            "RESTOCK_AT_TARGET | 850,000원 (목표가 860,000원) | [StockRadar] 목표가 이하로 재입고: RTX 5070 · 850,000원 (목표가 860,000원)",
            "REGISTRATION | '' | [StockRadar] 관심 제품 등록: RTX 5070"})
    void 메일_제목에_알림_종류와_제품이_보인다(NotificationType type, String status, String subject) throws Exception {
        given(mailSender.createMimeMessage()).willReturn(new MimeMessage((Session) null));

        assertThat(notificationMailService.sendEmailNotification("me@test.com", type, "RTX 5070", "https://shop.test/p", status)).isTrue();

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(sent.capture());
        assertThat(sent.getValue().getSubject()).isEqualTo(subject);
    }
}
