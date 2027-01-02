package org.example.stockradar.feature.board.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.dto.EmailAddress;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.HandledReportDto;
import org.example.stockradar.feature.board.dto.ReportRequestDto;
import org.example.stockradar.feature.board.dto.ReportedPostDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.Comments;
import org.example.stockradar.feature.board.entity.ReportReason;
import org.example.stockradar.feature.board.entity.ReportResult;
import org.example.stockradar.feature.board.entity.ReportTarget;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.example.stockradar.feature.board.repository.ReportRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 글과 댓글의 신고와 처리 (#265, ADR 0027) */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private static final int REPORTS_PER_PERSON = 10;
    private static final Duration PERSON_WINDOW = Duration.ofMinutes(10);
    // 비회원 글의 사이트 전체 한도와 따로 센다. 신고 도배로 글쓰기가 막히지 않게 한다
    private static final int GUEST_REPORTS_PER_SITE = 100;
    private static final Duration SITE_WINDOW = Duration.ofHours(1);
    private static final Duration GUEST_SAME_TARGET = Duration.ofDays(1);

    private final ReportRepository reportRepository;
    private final BoardRepository boardRepository;
    private final CommentRepository commentRepository;
    private final MemberRepository memberRepository;
    private final BoardAdminService boardAdminService;
    private final CommentService commentService;
    private final ReportCloser closer;
    private final RedisRateLimiter rateLimiter;
    private final TransactionTemplate transactionTemplate;

    /** 회원의 신고. 같은 대상은 한 번만 (DB의 유일 키) */
    public void reportAsMember(ReportTarget target, ReportRequestDto request, String memberId) {
        transactionTemplate.executeWithoutResult(status -> checkReportable(target, memberId, false)); // 거절할 신고로 횟수를 쓰지 않게 먼저 본다
        acquire("REPORT_MEMBER:" + memberId, REPORTS_PER_PERSON, PERSON_WINDOW, "신고는 10분에 10번까지 할 수 있습니다. 잠시 후 다시 시도해 주세요.");
        save(target, request, memberId);
    }

    /** 비회원의 신고. IP는 횟수를 세는 데만 쓰고 저장하지 않는다. 같은 대상은 IP마다 하루에 한 번 */
    public void reportAsGuest(ReportTarget target, ReportRequestDto request, String ip) {
        BoardWriteGuard.checkIp(ip);
        transactionTemplate.executeWithoutResult(status -> checkReportable(target, null, false));
        acquire("REPORT_IP:" + ip, REPORTS_PER_PERSON, PERSON_WINDOW, "신고는 10분에 10번까지 할 수 있습니다. 잠시 후 다시 시도해 주세요.");
        String sameTarget = "REPORT_SAME:" + ip + ":" + target.type() + ":" + target.id();
        if (!rateLimiter.tryAcquire(sameTarget, 1, GUEST_SAME_TARGET)) {
            throw new BusinessException(ErrorCode.ALREADY_REPORTED);
        }
        try {
            acquire("GUEST_REPORT_ALL", GUEST_REPORTS_PER_SITE, SITE_WINDOW, "지금은 비회원 신고가 많아 잠시 받을 수 없습니다. 로그인하면 바로 신고할 수 있습니다.");
            save(target, request, null);
        } catch (RuntimeException e) {
            rateLimiter.reset(sameTarget); // 접수하지 못했으면 다시 신고할 수 있게 둔다
            throw e;
        }
    }

    private void save(ReportTarget target, ReportRequestDto request, String memberId) {
        transactionTemplate.executeWithoutResult(status -> {
            Long memberCode = checkReportable(target, memberId, true);
            int inserted = reportRepository.insert(target.isBoard() ? target.id() : null, target.isBoard() ? null : target.id(), memberCode,
                    request.reason().name(), StringUtils.hasText(request.detail()) ? request.detail().strip() : null,
                    StringUtils.hasText(request.email()) ? EmailAddress.normalize(request.email()) : null, LocalDateTime.now());
            if (inserted == 0) {
                throw new BusinessException(ErrorCode.ALREADY_REPORTED);
            }
        });
        log.info("신고 접수: {} {}, 이유={}", target.type(), target.id(), request.reason());
    }

    /**
     * 지우지 않은 남의 글이나 댓글인지 본다. 신고한 회원의 번호를 돌려준다 (비회원은 null).
     * lock이면 글 → 댓글 순서로 잠가(#107), 넣는 동안 지워져 없는 글의 신고가 남지 않게 한다
     */
    private Long checkReportable(ReportTarget target, String memberId, boolean lock) {
        Member author = target.isBoard() ? findBoard(target.id(), lock).getMember() : findComment(target.id(), lock).getMember();
        if (memberId == null) {
            return null;
        }
        Member member = memberRepository.findByMemberId(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        if (author != null && author.getMemberCode().equals(member.getMemberCode())) {
            throw new BusinessException(ErrorCode.OWN_REPORT);
        }
        return member.getMemberCode();
    }

    private Board findBoard(Long boardId, boolean lock) {
        return (lock ? boardRepository.findForLike(boardId) : boardRepository.findByBoardIdAndDeletedAtIsNull(boardId))
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
    }

    private Comments findComment(Long commentId, boolean lock) {
        Comments comment = commentRepository.findByCommentIdAndDeletedAtIsNull(commentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND));
        findBoard(comment.getBoard().getBoardId(), lock); // 지운 글의 댓글은 보이지 않는다
        if (lock && commentRepository.findForReply(commentId).isEmpty()) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }
        return comment;
    }

    /** 처리하지 않은 신고를 대상마다 묶은 목록. 최근에 신고된 것부터. 대상이 늘어도 쿼리 수는 같다 */
    @Transactional(readOnly = true)
    public Page<ReportedPostDto> findOpenReports(Pageable pageable) {
        return toDtos(reportRepository.findOpenGroups(pageable), line -> line.resolvedAt() == null, ReportService::toDto);
    }

    /** 처리할 신고가 있는 글과 댓글의 수. 위 목록의 줄 수와 같다 */
    @Transactional(readOnly = true)
    public long countOpenTargets() {
        return reportRepository.countOpenTargets();
    }

    /** 처리한 신고(#352)와 관리자가 신고 없이 지운 글과 댓글(#353)을 대상마다 묶은 목록. 최근에 처리하거나 지운 것부터 */
    @Transactional(readOnly = true)
    public Page<HandledReportDto> findHandledReports(Pageable pageable) {
        Page<ReportRepository.Group> groups = reportRepository.findHandledTargets(pageable)
                .map(target -> new ReportRepository.Group(target.getBoardId(), target.getCommentId(), 0)); // 처리한 신고는 이메일을 지웠다
        return toDtos(groups, line -> line.resolvedAt() != null, (target, group, post, lines) -> {
            Optional<ReportRepository.Line> last = lines.stream().max(Comparator.comparing(ReportRepository.Line::resolvedAt));
            LocalDateTime handledAt = Stream.of(last.map(ReportRepository.Line::resolvedAt).orElse(null), post.deletedByAdmin() ? post.deletedAt() : null)
                    .filter(Objects::nonNull).max(Comparator.naturalOrder()).orElseThrow();
            return new HandledReportDto(toDto(target, group, post, lines), last.map(ReportRepository.Line::result).orElse(null), handledAt,
                    post.deletedAt() != null, post.deletedByAdmin(), post.boardDeletedAt() != null);
        });
    }

    private interface RowMapper<T> {
        T map(ReportTarget target, ReportRepository.Group group, ReportRepository.Post post, List<ReportRepository.Line> lines);
    }

    private <T> Page<T> toDtos(Page<ReportRepository.Group> groups, Predicate<ReportRepository.Line> included, RowMapper<T> mapper) {
        List<Long> boardIds = groups.stream().map(ReportRepository.Group::boardId).filter(Objects::nonNull).toList();
        List<Long> commentIds = groups.stream().map(ReportRepository.Group::commentId).filter(Objects::nonNull).toList();
        Map<ReportTarget, ReportRepository.Post> posts = new HashMap<>();
        reportRepository.findBoards(boardIds).forEach(post -> posts.put(ReportTarget.board(post.boardId()), post));
        reportRepository.findComments(commentIds).forEach(post -> posts.put(ReportTarget.comment(post.commentId()), post));
        Map<ReportTarget, List<ReportRepository.Line>> lines = reportRepository.findLines(boardIds, commentIds).stream().filter(included)
                .collect(Collectors.groupingBy(line -> target(line.boardId(), line.commentId())));
        return groups.map(group -> {
            ReportTarget target = target(group.boardId(), group.commentId());
            return mapper.map(target, group, posts.get(target), lines.getOrDefault(target, List.of()));
        });
    }

    private static ReportTarget target(Long boardId, Long commentId) {
        return boardId != null ? ReportTarget.board(boardId) : ReportTarget.comment(commentId);
    }

    private static ReportedPostDto toDto(ReportTarget target, ReportRepository.Group group, ReportRepository.Post post, List<ReportRepository.Line> lines) {
        Map<ReportReason, Long> counts = lines.stream().collect(Collectors.groupingBy(ReportRepository.Line::reason, Collectors.counting()));
        List<ReportedPostDto.ReasonCount> reasons = counts.entrySet().stream()
                .sorted(Map.Entry.<ReportReason, Long>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()))
                .map(count -> new ReportedPostDto.ReasonCount(count.getKey(), count.getValue())).toList();
        List<ReportedPostDto.Detail> details = lines.stream().filter(line -> line.detail() != null)
                .map(line -> new ReportedPostDto.Detail(line.reason(), line.detail(), line.createdAt())).toList();
        // 신고 없이 지운 것은 신고가 없으므로 지운 때를 쓴다 (#353)
        LocalDateTime firstAt = lines.isEmpty() ? post.deletedAt() : lines.get(lines.size() - 1).createdAt();
        LocalDateTime lastAt = lines.isEmpty() ? post.deletedAt() : lines.get(0).createdAt();
        return new ReportedPostDto(target.type(), post.boardId(), post.commentId(), post.boardTitle(), post.content(), post.imageCount(),
                Stream.of(post.nickname(), post.guestNickname()).filter(Objects::nonNull).findFirst().orElse(Member.WITHDRAWN_NAME),
                post.guestNickname() != null, post.updatedAt() != null && post.updatedAt().isAfter(firstAt),
                lastAt, lines.size(), reasons, details, group.recipientCount());
    }

    /**
     * 신고를 처리한다. DELETED면 글이나 댓글도 지운다 (지금의 관리자 삭제).
     * 글 행을 먼저 잠그므로 동시에 두 번 눌러도 하나만 처리하고 메일도 한 번만 나간다
     */
    @Transactional(rollbackFor = Exception.class)
    public void resolve(ReportTarget target, ReportResult result) {
        if (target.isBoard()) {
            findBoard(target.id(), true);
        } else {
            findComment(target.id(), true);
        }
        if (closer.close(target, result) == 0) {
            throw new BusinessException(ErrorCode.REPORT_ALREADY_RESOLVED);
        }
        if (result == ReportResult.DELETED) {
            if (target.isBoard()) {
                boardAdminService.deleteBoardByAdmin(target.id());
            } else {
                commentService.deleteCommentByAdmin(target.id());
            }
        }
        log.info("신고 처리: {} {}, 결과={}", target.type(), target.id(), result);
    }

    private void acquire(String key, int limit, Duration window, String message) {
        if (!rateLimiter.tryAcquire(key, limit, window)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, message);
        }
    }
}
