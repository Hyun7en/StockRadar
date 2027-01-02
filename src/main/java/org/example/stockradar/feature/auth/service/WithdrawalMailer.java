package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** 탈퇴가 끝났다는 메일 (#366). 탈퇴가 커밋된 뒤에 보내고, 실패해도 탈퇴는 그대로이며 다시 보내지 않는다 (주소가 남아 있지 않다) */
@Slf4j
@Component
@RequiredArgsConstructor
public class WithdrawalMailer {

    private static final String SUBJECT = "[StockRadar] 탈퇴가 끝났습니다";

    private static final String TEXT = """
            회원 탈퇴가 끝났습니다. 그동안 이용해 주셔서 고맙습니다.

            지운 것
            - 이메일, 비밀번호, 닉네임, 휴대폰 번호, 소셜 계정 연결
            - 알림 받는 제품과 목표가, 알림 설정과 발송 기록
            - 고객문의와 답변

            남은 것
            - 커뮤니티에 쓴 글과 댓글, 글에 붙인 사진. 작성자는 탈퇴한 회원으로 보입니다.
            - 다시 가입하는 것을 막으려고 이메일과 소셜 계정을 알아볼 수 없게 바꾼 값. 30일 동안 둡니다.

            탈퇴하고 30일 동안은 같은 이메일이나 소셜 계정으로 다시 가입할 수 없습니다.

            본인이 하지 않았다면 이 메일에 답장해 주세요.""";

    private final TextMailService mailService;

    /** 주소가 로그에 남지 않게 toString에는 넣지 않는다 */
    record Withdrawn(String email) {
        @Override
        public String toString() {
            return "Withdrawn[]";
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(Withdrawn withdrawn) {
        try {
            mailService.sendMail(withdrawn.email(), SUBJECT, TEXT);
        } catch (MailException e) {
            log.warn("탈퇴 완료 메일 발송 실패: {}", e.getClass().getSimpleName()); // 메시지에 주소가 들어갈 수 있어 남기지 않는다
        }
    }
}
