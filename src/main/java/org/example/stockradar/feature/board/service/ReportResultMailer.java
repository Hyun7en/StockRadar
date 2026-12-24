package org.example.stockradar.feature.board.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.service.SmtpMailService;
import org.example.stockradar.feature.board.entity.ReportResult;
import org.example.stockradar.feature.board.entity.ReportTarget;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Set;

/**
 * 신고 결과 메일 (#265). 처리가 커밋된 뒤에 보내고, 실패해도 처리는 그대로 둔다.
 * 남의 주소를 적을 수 있으므로 문구는 정해져 있고 글과 신고의 내용을 넣지 않는다 (ADR 0027).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReportResultMailer {

    private static final String SUBJECT = "[StockRadar] 신고 처리 결과";

    private final SmtpMailService mailService;

    /** 주소가 로그에 남지 않게 toString에는 개수만 넣는다 */
    record ReportsClosed(ReportTarget.Type type, ReportResult result, Set<String> emails) {
        @Override
        public String toString() {
            return "ReportsClosed[" + type + ", " + result + ", " + emails.size() + "명]";
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(ReportsClosed closed) {
        String text = text(closed.type(), closed.result());
        for (String email : closed.emails()) {
            try {
                mailService.sendMail(email, SUBJECT, text);
            } catch (MailException e) {
                log.warn("신고 결과 메일 발송 실패: {}", e.getClass().getSimpleName()); // 메시지에 주소가 들어갈 수 있어 남기지 않는다
            }
        }
    }

    static String text(ReportTarget.Type type, ReportResult result) {
        String post = type == ReportTarget.Type.BOARD ? "글" : "댓글";
        return (result == ReportResult.DELETED
                ? "신고하신 " + post + "이 지워졌습니다."
                : "신고하신 " + post + "을 확인했습니다. 규칙에 어긋나지 않아 그대로 두었습니다.")
                + "\n\n이 주소는 신고 결과를 알리는 데만 썼고 저장해 두지 않습니다."
                + "\n신고한 적이 없다면 다른 사람이 주소를 잘못 적은 것이니 이 메일을 무시하셔도 됩니다.";
    }
}
