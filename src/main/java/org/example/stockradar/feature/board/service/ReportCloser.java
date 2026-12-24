package org.example.stockradar.feature.board.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.board.entity.Report;
import org.example.stockradar.feature.board.entity.ReportResult;
import org.example.stockradar.feature.board.entity.ReportTarget;
import org.example.stockradar.feature.board.repository.ReportRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 처리하지 않은 신고를 끝내고, 이메일을 남긴 사람에게 보낼 메일을 커밋 뒤로 맡긴다 (#265).
 * 글이나 댓글을 지우는 모든 길이 여기를 부른다. 그러지 않으면 이미 없는 글이 관리자 목록에 남는다.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ReportCloser {

    private final ReportRepository reportRepository;
    private final ApplicationEventPublisher events;

    /** 글을 지웠다. 함께 안 보이게 된 댓글의 신고도 끝낸다 */
    public void boardDeleted(Long boardId) {
        reportRepository.flush(); // 글을 지운 것을 먼저 써서 글 행을 잠근다. 신고도 글 행부터 잠그므로 이 뒤로는 들어오지 못한다
        close(ReportTarget.board(boardId), ReportResult.DELETED);
        List<Long> commentIds = reportRepository.findOpenCommentIds(boardId);
        if (!commentIds.isEmpty()) {
            close(ReportTarget.Type.COMMENT, reportRepository.findOpenByComments(commentIds), ReportResult.DELETED);
        }
    }

    /** 댓글을 지웠다. 답글은 남으므로 답글의 신고는 그대로 둔다 */
    public void commentDeleted(Long commentId) {
        close(ReportTarget.comment(commentId), ReportResult.DELETED);
    }

    /** 끝낸 신고 수. 이미 처리했으면 0이다. 대상의 글 행을 잠근 뒤에 부른다 */
    int close(ReportTarget target, ReportResult result) {
        List<Report> reports = target.isBoard() ? reportRepository.findOpenByBoard(target.id())
                : reportRepository.findOpenByComments(List.of(target.id()));
        return close(target.type(), reports, result);
    }

    private int close(ReportTarget.Type type, List<Report> reports, ReportResult result) {
        // 같은 주소로 여러 번 신고했어도 메일은 한 통
        Set<String> emails = reports.stream().map(Report::getEmail).filter(Objects::nonNull).collect(Collectors.toSet());
        LocalDateTime now = LocalDateTime.now();
        reports.forEach(report -> report.resolve(result, now));
        reportRepository.flush(); // 뒤에 오는 쿼리가 영속성 컨텍스트를 비워도(clearAutomatically) 남게
        if (!emails.isEmpty()) {
            events.publishEvent(new ReportResultMailer.ReportsClosed(type, result, emails));
        }
        return reports.size();
    }
}
