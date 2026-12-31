package org.example.stockradar.feature.inquiry.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.service.SmtpMailService;
import org.example.stockradar.feature.inquiry.entity.InquiryMailStatus;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryProcessingRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;

/** 문의 답변이 왔다는 메일 (#336). 문의와 답변의 내용은 넣지 않고 내 문의로 안내한다 (#342). 답변이 커밋된 뒤에 보내고, 실패해도 답변은 그대로 두고 결과만 적는다 (#110) */
@Slf4j
@Component
@RequiredArgsConstructor
public class InquiryAnswerMailer {

    private static final String SUBJECT = "[StockRadar] 문의에 답변이 등록되었습니다";

    /** 메일의 링크가 여는 React 화면 주소 (app.frontend-url, ADR 0010) */
    @Value("${app.frontend-url}")
    private String frontendUrl;

    private final SmtpMailService mailService;
    private final CustomerInquiryProcessingRepository processingRepository;

    /** 주소가 로그에 남지 않게 toString에는 번호만 넣는다 */
    record AnswerMail(Long inquiryId, LocalDateTime requestedAt, String email) {
        @Override
        public String toString() {
            return "AnswerMail[inquiryId=" + inquiryId + "]";
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(AnswerMail mail) {
        InquiryMailStatus result = InquiryMailStatus.SENT;
        try {
            mailService.sendMail(mail.email(), SUBJECT, text());
        } catch (MailException e) {
            log.warn("문의 {} 답변 메일 발송 실패: {}", mail.inquiryId(), e.getClass().getSimpleName()); // 메시지에 주소가 들어갈 수 있어 남기지 않는다
            result = InquiryMailStatus.FAILED;
        }
        processingRepository.finishMail(mail.inquiryId(), mail.requestedAt(), result);
    }

    private String text() {
        return "보내신 문의에 답변이 등록되었습니다. 답변은 내 문의에서 볼 수 있습니다."
                + "\n\n" + frontendUrl + "/profile/inquiries"
                + "\n\n로그인하지 않았다면 로그인한 뒤에 보입니다.";
    }
}
