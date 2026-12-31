package org.example.stockradar.feature.auth.service;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class SmtpMailServiceTest {

    /** 전에는 로그만 남기고 돌아가, 부르는 쪽이 보낸 것으로 알았다 (#336) */
    @Test
    void 메일을_만들지_못하면_보내지_않았다고_알린다() {
        JavaMailSender sender = mock(JavaMailSender.class);
        given(sender.createMimeMessage()).willReturn(new MimeMessage((Session) null));

        assertThatThrownBy(() -> new SmtpMailService(sender).sendMail("주소 아님@", "제목", "내용"))
                .isInstanceOf(MailPreparationException.class);
        verify(sender, never()).send(any(MimeMessage.class));
    }
}
