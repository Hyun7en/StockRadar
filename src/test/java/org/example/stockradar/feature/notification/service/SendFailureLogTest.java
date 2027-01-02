package org.example.stockradar.feature.notification.service;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import net.nurigo.sdk.message.service.DefaultMessageService;
import org.example.stockradar.feature.auth.service.CoolsmsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import org.thymeleaf.spring6.SpringTemplateEngine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

/** 발송 실패 로그에 받는 사람 주소·번호가 남지 않아야 한다 (#139) */
@ExtendWith(OutputCaptureExtension.class)
class SendFailureLogTest {

    @Test
    void 메일_발송_실패_로그에_주소가_없다(CapturedOutput output) {
        JavaMailSender sender = mock(JavaMailSender.class);
        given(sender.createMimeMessage()).willReturn(new MimeMessage((Session) null));
        willThrow(new MailSendException("550 <user@test.com>: unknown user")).given(sender).send(any(MimeMessage.class));

        boolean sent = new NotificationMailService(sender, mock(SpringTemplateEngine.class)).sendHtmlEmail("user@test.com", "알림", "본문");

        assertThat(sent).isFalse();
        assertThat(output).contains("MailSendException").doesNotContain("user@test.com");
    }

    @Test
    void 문자_발송_실패_로그에_번호가_없다(CapturedOutput output) {
        DefaultMessageService api = mock(DefaultMessageService.class);
        given(api.sendOne(any())).willThrow(new IllegalStateException("invalid number 01012345678"));
        CoolsmsService service = new CoolsmsService("key", "secret", "0200000000");
        ReflectionTestUtils.setField(service, "messageService", api);

        assertThat(service.sendSms("01012345678", "본문")).isFalse();
        assertThat(output).contains("IllegalStateException").doesNotContain("01012345678");
    }
}
