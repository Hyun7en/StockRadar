package org.example.stockradar.feature.board.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 비회원 글·댓글의 작성 IP를 3개월만 두고 매일 새벽 2시 10분에 지운다 (#215, ADR 0023).
 * 지운 글·댓글도 지우고, 닉네임과 비밀번호는 남긴다 (글이 남아 있는 동안 고치거나 지울 수 있게).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GuestIpCleanupScheduler {

    static final int RETENTION_MONTHS = 3;

    private final BoardRepository boardRepository;
    private final CommentRepository commentRepository;

    @Scheduled(cron = "0 10 2 * * *")
    @Transactional
    public void clearOldGuestIps() {
        LocalDateTime before = LocalDateTime.now().minusMonths(RETENTION_MONTHS);
        int boards = boardRepository.clearGuestIpBefore(before);
        int comments = commentRepository.clearGuestIpBefore(before);
        log.info("{}개월 지난 비회원 작성 IP 삭제: 글 {}건, 댓글 {}건", RETENTION_MONTHS, boards, comments);
    }
}
