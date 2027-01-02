package org.example.stockradar.feature.board.service;

import jakarta.persistence.EntityManagerFactory;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.TextMailService;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.CommentEditRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.dto.HandledReportDto;
import org.example.stockradar.feature.board.dto.ReportRequestDto;
import org.example.stockradar.feature.board.dto.ReportedPostDto;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.example.stockradar.feature.board.entity.ReportReason;
import org.example.stockradar.feature.board.entity.ReportResult;
import org.example.stockradar.feature.board.entity.ReportTarget;
import org.example.stockradar.feature.board.image.BoardImageLinker;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willReturn;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/** 신고와 처리 (#265). 잠금과 유일 키, 커밋 뒤의 메일까지 보도록 실제 MySQL에서 커밋한다. 횟수 제한은 메모리로 흉내 낸다 */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.properties.hibernate.generate_statistics=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({ReportService.class, ReportCloser.class, ReportResultMailer.class, BoardService.class, BoardAdminService.class, BoardImageLinker.class, CommentService.class, BoardWriteGuard.class})
class ReportServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean RedisRateLimiter rateLimiter;
    @MockitoBean TextMailService mailService;

    @Autowired ReportService reportService;
    @Autowired BoardService boardService;
    @Autowired BoardAdminService boardAdminService;
    @Autowired CommentService commentService;
    @Autowired MemberRepository memberRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;
    @Autowired TransactionTemplate transactionTemplate;

    private final Map<String, Integer> counts = new ConcurrentHashMap<>();
    private String author;
    private String me;
    private Long boardId;
    private ReportTarget board;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM report"); // 목록은 전체를 세므로 앞 테스트의 신고와 관리자가 지운 것을 비운다
        jdbc.update("UPDATE board SET deleted_by_admin = 0");
        jdbc.update("UPDATE comments SET deleted_by_admin = 0");
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any())).willAnswer(call ->
                counts.merge(call.getArgument(0), 1, Integer::sum) <= call.<Integer>getArgument(1));
        willAnswer(call -> counts.remove(call.<String>getArgument(0))).given(rateLimiter).reset(anyString());
        given(passwordEncoder.matches("pw", "hash")).willReturn(true);
        author = member();
        me = member();
        boardId = newBoard("제목");
        board = ReportTarget.board(boardId);
    }

    private String member() {
        String memberId = UUID.randomUUID() + "@test.com";
        memberRepository.save(new Member(memberId, "hash", memberId.substring(0, 12), null, Role.MEMBER));
        return memberId;
    }

    private Long newBoard(String title) {
        return boardService.saveBoard(new BoardRequestDto(title, "본문"), author).getBoardId();
    }

    private Long comment(Long parentId, String content) {
        return commentService.insertComment(boardId, CommentRequestDto.builder().parentId(parentId).content(content).build(), author);
    }

    private static ReportRequestDto spam() {
        return spam(null);
    }

    private static ReportRequestDto spam(String email) {
        return new ReportRequestDto(ReportReason.SPAM, null, email);
    }

    private int count(String where, Object... args) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM report WHERE " + where, Integer.class, args);
    }

    private Page<ReportedPostDto> reports() {
        return reportService.findOpenReports(PageRequest.of(0, 10));
    }

    private Page<HandledReportDto> handled() {
        return reportService.findHandledReports(PageRequest.of(0, 10));
    }

    private static ErrorCode code(Throwable e) {
        return ((BusinessException) (e instanceof ExecutionException ? e.getCause() : e)).getErrorCode();
    }

    /** 모두 동시에 부르고, 실패한 것의 오류 코드를 돌려준다 */
    private static List<ErrorCode> runAtOnce(List<Callable<Void>> requests) throws Exception {
        List<ErrorCode> errors = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            for (Future<Void> f : pool.invokeAll(requests)) {
                try {
                    f.get();
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(BusinessException.class); // 데드락이면 여기서 실패
                    errors.add(code(e));
                }
            }
        } finally {
            pool.shutdown();
        }
        return errors;
    }

    private static List<Callable<Void>> times(int n, Runnable request) {
        List<Callable<Void>> requests = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            requests.add(() -> {
                request.run();
                return null;
            });
        }
        return requests;
    }

    @Test
    void 회원과_비회원이_글과_댓글과_답글을_신고한다() {
        Long commentId = comment(null, "댓글");
        Long replyId = comment(commentId, "답글");

        reportService.reportAsMember(board, new ReportRequestDto(ReportReason.ABUSE, "  자세한 내용  ", " Me@Test.com "), me);
        reportService.reportAsGuest(ReportTarget.comment(commentId), new ReportRequestDto(ReportReason.OTHER, " ", ""), "1.2.3.4");
        reportService.reportAsGuest(ReportTarget.comment(replyId), spam(), "1.2.3.4");

        assertThat(jdbc.queryForMap("SELECT * FROM report WHERE board_id = ?", boardId))
                .containsEntry("reason", "ABUSE").containsEntry("detail", "자세한 내용").containsEntry("email", "me@test.com")
                .containsEntry("member_code", memberRepository.findByMemberId(me).getMemberCode())
                .containsEntry("comment_id", null).containsEntry("resolved_at", null).containsEntry("result", null);
        assertThat(count("comment_id = ? AND board_id IS NULL AND member_code IS NULL AND detail IS NULL AND email IS NULL", commentId)).isOne();
        assertThat(count("comment_id = ?", replyId)).isOne();
    }

    @Test
    void 자기_글과_댓글은_신고할_수_없다() {
        Long commentId = comment(null, "댓글");

        assertThatThrownBy(() -> reportService.reportAsMember(board, spam(), author)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.OWN_REPORT);
        assertThatThrownBy(() -> reportService.reportAsMember(ReportTarget.comment(commentId), spam(), author))
                .extracting(ReportServiceTest::code).isEqualTo(ErrorCode.OWN_REPORT);
        assertThat(count("1 = 1")).isZero();
        assertThat(counts).isEmpty(); // 거절한 신고는 횟수를 쓰지 않는다
    }

    @Test
    void 지웠거나_없는_글과_댓글은_404이고_횟수를_쓰지_않는다() {
        Long deleted = comment(null, "지운 댓글");
        Long onDeletedBoard = comment(null, "지운 글의 댓글");
        commentService.deleteCommentByAdmin(deleted);
        assertThatThrownBy(() -> reportService.reportAsGuest(ReportTarget.comment(deleted), spam(), "1.2.3.4"))
                .extracting(ReportServiceTest::code).isEqualTo(ErrorCode.COMMENT_NOT_FOUND);
        boardAdminService.deleteBoardByAdmin(boardId);

        for (ReportTarget target : List.of(board, ReportTarget.board(-1L), ReportTarget.comment(onDeletedBoard))) {
            assertThatThrownBy(() -> reportService.reportAsMember(target, spam(), me)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);
            assertThatThrownBy(() -> reportService.reportAsGuest(target, spam(), "1.2.3.4")).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        }
        assertThat(counts).isEmpty();
    }

    @Test
    void 같은_사람이_같은_대상을_동시에_여러_번_신고해도_하나다() throws Exception {
        List<ErrorCode> asMember = runAtOnce(times(8, () -> reportService.reportAsMember(board, spam(), me)));
        assertThat(asMember).hasSize(7).containsOnly(ErrorCode.ALREADY_REPORTED);
        List<ErrorCode> asGuest = runAtOnce(times(8, () -> reportService.reportAsGuest(board, spam(), "1.2.3.4")));
        assertThat(asGuest).hasSize(7).containsOnly(ErrorCode.ALREADY_REPORTED);
        assertThat(count("board_id = ?", boardId)).isEqualTo(2);

        // 다른 사람과 다른 대상은 따로 받는다
        reportService.reportAsGuest(board, spam(), "5.6.7.8");
        reportService.reportAsMember(ReportTarget.comment(comment(null, "댓글")), spam(), me);
        assertThat(count("1 = 1")).isEqualTo(4);
    }

    @Test
    void 십_분에_열_번을_넘으면_막고_비회원_글의_한도는_쓰지_않는다() {
        for (int i = 0; i < 10; i++) {
            Long id = newBoard("글 " + i);
            reportService.reportAsMember(ReportTarget.board(id), spam(), me);
            reportService.reportAsGuest(ReportTarget.board(id), spam(), "1.2.3.4");
        }

        assertThatThrownBy(() -> reportService.reportAsMember(board, spam(), me)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        assertThatThrownBy(() -> reportService.reportAsGuest(board, spam(), "1.2.3.4")).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        reportService.reportAsGuest(board, spam(), "5.6.7.8");
        assertThat(counts).containsEntry("GUEST_REPORT_ALL", 11).doesNotContainKey("GUEST_WRITE_ALL");
    }

    @Test
    void 비회원_신고가_사이트_전체_한도를_넘으면_비회원만_막고_다시_신고할_수_있게_둔다() {
        counts.put("GUEST_REPORT_ALL", 100);

        assertThatThrownBy(() -> reportService.reportAsGuest(board, spam(), "1.2.3.4")).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        reportService.reportAsMember(board, spam(), me);

        counts.remove("GUEST_REPORT_ALL");
        reportService.reportAsGuest(board, spam(), "1.2.3.4"); // "이미 신고했습니다"가 아니다
        assertThat(count("board_id = ?", boardId)).isEqualTo(2);
    }

    @Test
    void 꾸민_IP는_거절한다() {
        assertThatThrownBy(() -> reportService.reportAsGuest(board, spam(), "x".repeat(200))).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.INVALID_INPUT);
        assertThat(counts).isEmpty();
    }

    @Test
    void 관리자_목록은_대상마다_묶고_최근에_신고된_것부터_준다() {
        Long commentId = comment(null, "신고된 댓글");
        reportService.reportAsGuest(board, new ReportRequestDto(ReportReason.SPAM, "먼저 남긴 말", "a@test.com"), "1.1.1.1");
        reportService.reportAsGuest(ReportTarget.comment(commentId), spam(), "1.1.1.1");
        reportService.reportAsGuest(board, new ReportRequestDto(ReportReason.ABUSE, null, "A@test.com"), "2.2.2.2");
        reportService.reportAsMember(board, new ReportRequestDto(ReportReason.ABUSE, "나중에 남긴 말", null), me);

        Page<ReportedPostDto> page = reports();

        assertThat(page.getTotalElements()).isEqualTo(2);
        ReportedPostDto first = page.getContent().get(0);
        assertThat(first.type()).isEqualTo(ReportTarget.Type.BOARD);
        assertThat(first.boardId()).isEqualTo(boardId);
        assertThat(first.commentId()).isNull();
        assertThat(first.boardTitle()).isEqualTo("제목");
        assertThat(first.content()).isEqualTo("본문");
        assertThat(first.nickname()).isEqualTo(author.substring(0, 12));
        assertThat(first.guest()).isFalse();
        assertThat(first.editedAfterReport()).isFalse();
        assertThat(first.reportCount()).isEqualTo(3);
        assertThat(first.reasons()).containsExactly(new ReportedPostDto.ReasonCount(ReportReason.ABUSE, 2), new ReportedPostDto.ReasonCount(ReportReason.SPAM, 1));
        assertThat(first.details()).extracting(ReportedPostDto.Detail::text).containsExactly("나중에 남긴 말", "먼저 남긴 말");
        assertThat(first.recipientCount()).isOne(); // 같은 주소는 한 사람
        ReportedPostDto second = page.getContent().get(1);
        assertThat(second.type()).isEqualTo(ReportTarget.Type.COMMENT);
        assertThat(second.boardId()).isEqualTo(boardId);
        assertThat(second.commentId()).isEqualTo(commentId);
        assertThat(second.boardTitle()).isEqualTo("제목");
        assertThat(second.content()).isEqualTo("신고된 댓글");
        assertThat(JsonMapper.builder().build().writeValueAsString(page.getContent())).doesNotContain("a@test.com").doesNotContain(author).doesNotContain(me);
    }

    @Test
    void 관리자_목록은_비회원과_탈퇴한_회원과_신고_뒤에_고친_글을_구분한다() {
        BoardRequestDto guestPost = BoardRequestDto.builder().boardTitle("비회원 글").content("내용")
                .category(BoardCategory.FREE).guestNickname("손님").guestPassword("1234").build();
        given(passwordEncoder.encode(any())).willReturn("guest-hash");
        Long guestBoard = boardService.saveGuestBoard(guestPost, "1.2.3.4").getBoardId();
        Long withdrawn = newBoard("탈퇴한 회원의 글");
        jdbc.update("UPDATE board SET member_code = NULL WHERE board_id = ?", withdrawn);
        boardService.updateBoard(boardId, new BoardRequestDto("신고 전에 고침", "본문"), author);
        for (Long id : List.of(boardId, guestBoard, withdrawn)) {
            reportService.reportAsMember(ReportTarget.board(id), spam(), me);
        }

        assertThat(reports().getContent()).extracting(ReportedPostDto::nickname, ReportedPostDto::guest).containsExactly(
                org.assertj.core.groups.Tuple.tuple(Member.WITHDRAWN_NAME, false),
                org.assertj.core.groups.Tuple.tuple("손님", true),
                org.assertj.core.groups.Tuple.tuple(author.substring(0, 12), false));
        assertThat(reports().getContent()).noneMatch(ReportedPostDto::editedAfterReport);

        boardService.updateBoard(boardId, new BoardRequestDto("신고 뒤에 고침", "본문"), author);
        reportService.reportAsGuest(board, spam(), "1.2.3.4"); // 고친 뒤에 또 신고해도 처음 신고를 기준으로 본다

        assertThat(reports().getContent().get(0)).satisfies(r -> {
            assertThat(r.boardTitle()).isEqualTo("신고 뒤에 고침");
            assertThat(r.editedAfterReport()).isTrue();
        });
    }

    @Test
    void 신고된_뒤에_고친_댓글도_구분한다() {
        Long before = comment(null, "신고 전에 고침");
        Long after = comment(null, "신고 뒤에 고침");
        commentService.editComment(before, new CommentEditRequestDto("고친 댓글", null, null), author);
        reportService.reportAsMember(ReportTarget.comment(before), spam(), me);
        reportService.reportAsMember(ReportTarget.comment(after), spam(), me);
        commentService.editComment(after, new CommentEditRequestDto("고친 댓글", null, null), author);

        assertThat(reports().getContent()).extracting(ReportedPostDto::commentId, ReportedPostDto::content, ReportedPostDto::editedAfterReport)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(after, "고친 댓글", true), org.assertj.core.groups.Tuple.tuple(before, "고친 댓글", false));
    }

    @Test
    void 열_개씩_나누고_대상과_신고가_늘어도_쿼리_수가_같다() {
        Statistics statistics = emf.unwrap(SessionFactory.class).getStatistics();
        assertThat(reports().getContent()).isEmpty();
        List<ReportTarget> targets = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            targets.add(ReportTarget.board(newBoard("글 " + i)));
            targets.add(ReportTarget.comment(comment(null, "댓글 " + i)));
        }
        for (int i = 0; i < 12; i++) {
            reportService.reportAsGuest(targets.get(i), spam(), "1.1.1." + i);
        }
        statistics.clear();
        assertThat(reports().getContent()).hasSize(10);
        long before = statistics.getPrepareStatementCount();
        assertThat(reports().getTotalElements()).isEqualTo(12);
        assertThat(reportService.countOpenTargets()).isEqualTo(12);
        assertThat(reportService.findOpenReports(PageRequest.of(1, 10)).getContent()).hasSize(2)
                .extracting(ReportedPostDto::boardTitle).containsExactly("제목", "글 0");

        for (int i = 0; i < 12; i++) {
            reportService.reportAsGuest(targets.get(i), spam(), "2.2.2." + i);
        }
        statistics.clear();
        reports();
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(before);
    }

    @Test
    void 신고된_글에_붙은_사진_수를_알려_주고_댓글은_0이다() {
        for (int i = 0; i < 2; i++) {
            jdbc.update("INSERT INTO board_image (image_id, board_id, display_order, width, height, size_bytes, unattached_at) VALUES (?, ?, ?, 1, 1, 1, NOW(6))",
                    UUID.randomUUID().toString(), boardId, i);
        }
        reportService.reportAsMember(ReportTarget.comment(comment(null, "댓글")), spam(), me);
        reportService.reportAsMember(board, spam(), me);

        assertThat(reports().getContent()).extracting(ReportedPostDto::type, ReportedPostDto::imageCount)
                .containsExactlyInAnyOrder(tuple(ReportTarget.Type.BOARD, 2L), tuple(ReportTarget.Type.COMMENT, 0L));
    }

    @Test
    void 지우기는_글을_지우고_신고를_끝내고_결과를_메일로_보낸_뒤_이메일을_남기지_않는다() {
        reportService.reportAsGuest(board, spam("a@test.com"), "1.1.1.1");
        reportService.reportAsGuest(board, spam("a@test.com"), "2.2.2.2");
        reportService.reportAsGuest(board, spam("b@test.com"), "3.3.3.3");
        reportService.reportAsMember(board, spam(), me);

        reportService.resolve(board, ReportResult.DELETED);

        assertThatThrownBy(() -> boardService.findBoard(boardId)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        assertThat(count("board_id = ? AND result = 'DELETED' AND resolved_at IS NOT NULL AND email IS NULL", boardId)).isEqualTo(4);
        assertThat(reports().getContent()).isEmpty();
        for (String to : List.of("a@test.com", "b@test.com")) { // 같은 주소로 두 번 신고했어도 한 통
            verify(mailService, timeout(3000)).sendMail(eq(to), eq("[StockRadar] 신고 처리 결과"), contains("신고하신 글이 지워졌습니다."));
        }
        verify(mailService, after(300).times(2)).sendMail(anyString(), anyString(), anyString());
    }

    @Test
    void 문제없음은_글을_두고_신고만_끝내며_다시_신고하면_목록에_나온다() {
        reportService.reportAsMember(board, new ReportRequestDto(ReportReason.OTHER, "비밀 이야기", "a@test.com"), me);

        reportService.resolve(board, ReportResult.KEPT);

        assertThat(boardService.findBoard(boardId).boardTitle()).isEqualTo("제목");
        assertThat(count("board_id = ? AND result = 'KEPT' AND email IS NULL", boardId)).isOne();
        assertThat(reports().getContent()).isEmpty();
        verify(mailService, timeout(3000)).sendMail(eq("a@test.com"), anyString(), org.mockito.ArgumentMatchers.argThat(text ->
                text.contains("그대로 두었습니다") && !text.contains("제목") && !text.contains("본문") && !text.contains("비밀 이야기")));

        assertThatThrownBy(() -> reportService.reportAsMember(board, spam(), me)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.ALREADY_REPORTED);
        reportService.reportAsGuest(board, spam(), "1.1.1.1");
        assertThat(reports().getContent()).singleElement().satisfies(r -> assertThat(r.reportCount()).isOne());
    }

    @Test
    void 처리_완료_목록은_최근에_처리한_것부터_한_줄씩이고_이메일이_없다() {
        Long commentId = comment(null, "신고된 댓글");
        reportService.reportAsGuest(board, new ReportRequestDto(ReportReason.SPAM, "도배입니다", "a@test.com"), "1.1.1.1");
        reportService.reportAsMember(board, new ReportRequestDto(ReportReason.ABUSE, null, "b@test.com"), me);
        reportService.reportAsGuest(ReportTarget.comment(commentId), spam("c@test.com"), "1.1.1.1");
        assertThat(handled().getContent()).isEmpty();

        reportService.resolve(ReportTarget.comment(commentId), ReportResult.DELETED);
        reportService.resolve(board, ReportResult.KEPT);

        assertThat(handled().getTotalElements()).isEqualTo(2);
        HandledReportDto first = handled().getContent().get(0);
        assertThat(first.post().boardId()).isEqualTo(boardId);
        assertThat(first.post().commentId()).isNull();
        assertThat(first.post().reportCount()).isEqualTo(2);
        assertThat(first.post().reasons()).extracting(ReportedPostDto.ReasonCount::reason).containsExactlyInAnyOrder(ReportReason.SPAM, ReportReason.ABUSE);
        assertThat(first.post().details()).extracting(ReportedPostDto.Detail::text).containsExactly("도배입니다");
        assertThat(first.post().recipientCount()).isZero();
        assertThat(first).extracting(HandledReportDto::result, HandledReportDto::deleted, HandledReportDto::boardDeleted)
                .containsExactly(ReportResult.KEPT, false, false);
        assertThat(first.handledAt()).isEqualTo(jdbc.queryForObject("SELECT MAX(resolved_at) FROM report WHERE board_id = ?", LocalDateTime.class, boardId));
        HandledReportDto second = handled().getContent().get(1);
        assertThat(second.post().content()).isEqualTo("신고된 댓글"); // 지운 댓글도 내용이 나온다
        assertThat(second).extracting(HandledReportDto::result, HandledReportDto::deleted, HandledReportDto::boardDeleted)
                .containsExactly(ReportResult.DELETED, true, false);
        assertThat(JsonMapper.builder().build().writeValueAsString(handled().getContent())).doesNotContain("@test.com");
        verify(mailService, timeout(3000).times(3)).sendMail(anyString(), anyString(), anyString());
    }

    @Test
    void 두_번_처리한_글은_한_줄이고_마지막_결과를_보여_주며_새_신고는_미처리에만_센다() {
        Long later = newBoard("나중에 처리한 글");
        reportService.reportAsMember(board, spam(), me);
        reportService.reportAsMember(ReportTarget.board(later), spam(), me);
        reportService.resolve(board, ReportResult.KEPT);
        reportService.resolve(ReportTarget.board(later), ReportResult.KEPT);
        reportService.reportAsGuest(board, new ReportRequestDto(ReportReason.ABUSE, null, null), "1.1.1.1");

        // 처리한 뒤 다시 신고됐다: 양쪽에 나오고 서로의 신고를 세지 않는다
        assertThat(handled().getContent()).extracting(h -> h.post().boardId(), h -> h.post().reportCount(), h -> h.post().reasons().get(0).reason())
                .containsExactly(tuple(later, 1L, ReportReason.SPAM), tuple(boardId, 1L, ReportReason.SPAM));
        assertThat(reports().getContent()).singleElement().satisfies(r -> {
            assertThat(r.reportCount()).isOne();
            assertThat(r.reasons()).containsExactly(new ReportedPostDto.ReasonCount(ReportReason.ABUSE, 1));
        });

        reportService.resolve(board, ReportResult.DELETED);

        assertThat(reports().getContent()).isEmpty();
        assertThat(handled().getContent()).extracting(h -> h.post().boardId(), h -> h.post().reportCount(), HandledReportDto::result)
                .containsExactly(tuple(boardId, 2L, ReportResult.DELETED), tuple(later, 1L, ReportResult.KEPT));
    }

    @Test
    void 글이_지워지면_함께_안_보이는_댓글도_처리_완료에_내용이_나온다() {
        Long hidden = comment(null, "글과 함께 안 보이는 댓글");
        Long kept = newBoard("문제없음 뒤에 지운 글");
        reportService.reportAsMember(ReportTarget.comment(hidden), spam(), me);
        reportService.reportAsMember(ReportTarget.board(kept), spam(), me);
        reportService.resolve(ReportTarget.board(kept), ReportResult.KEPT);
        boardAdminService.deleteBoardByAdmin(kept);
        boardService.deleteBoard(boardId, "pw", author);

        assertThat(handled().getContent()).extracting(h -> h.post().content(), h -> h.post().boardTitle(), HandledReportDto::result, HandledReportDto::deleted, HandledReportDto::boardDeleted)
                .containsExactly(tuple("글과 함께 안 보이는 댓글", "제목", ReportResult.DELETED, false, true),
                        tuple("본문", "문제없음 뒤에 지운 글", ReportResult.KEPT, true, true));
    }

    @Test
    void 처리_완료도_열_개씩_나누고_줄과_신고가_늘어도_쿼리_수가_같다() {
        Statistics statistics = emf.unwrap(SessionFactory.class).getStatistics();
        List<ReportTarget> targets = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            targets.add(ReportTarget.board(newBoard("글 " + i)));
            targets.add(ReportTarget.comment(comment(null, "댓글 " + i)));
        }
        for (int i = 0; i < 12; i++) {
            reportService.reportAsGuest(targets.get(i), spam(), "1.1.1." + i);
            reportService.resolve(targets.get(i), ReportResult.KEPT);
        }
        statistics.clear();
        assertThat(handled().getContent()).hasSize(10);
        long before = statistics.getPrepareStatementCount();
        assertThat(handled().getTotalElements()).isEqualTo(12);
        assertThat(reportService.findHandledReports(PageRequest.of(1, 10)).getContent()).extracting(h -> h.post().boardTitle())
                .containsExactly("제목", "글 0"); // 먼저 처리한 것이 끝 쪽에

        for (int i = 0; i < 12; i++) {
            reportService.reportAsGuest(targets.get(i), spam(), "2.2.2." + i);
            reportService.resolve(targets.get(i), ReportResult.KEPT);
        }
        statistics.clear();
        assertThat(handled().getTotalElements()).isEqualTo(12);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(before);
    }

    @Test
    void 관리자가_신고_없이_지운_것도_처리_완료에_시간_순서로_한_줄씩_나오고_쪽이_맞는다() {
        List<ReportTarget> newestFirst = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ReportTarget reported = ReportTarget.board(newBoard("신고된 글 " + i));
            reportService.reportAsMember(reported, spam(), me);
            reportService.resolve(reported, i % 2 == 0 ? ReportResult.KEPT : ReportResult.DELETED);
            newestFirst.add(0, reported);
            ReportTarget deleted = ReportTarget.board(newBoard("바로 지운 글 " + i));
            boardAdminService.deleteBoardByAdmin(deleted.id());
            newestFirst.add(0, deleted);
            ReportTarget deletedComment = ReportTarget.comment(comment(null, "바로 지운 댓글 " + i));
            commentService.deleteCommentByAdmin(deletedComment.id());
            newestFirst.add(0, deletedComment);
        }
        boardService.deleteBoard(newBoard("쓴 사람이 지운 글"), "pw", author); // 신고도 없고 관리자가 지우지도 않아 나오지 않는다
        ReportTarget keptThenDeleted = newestFirst.remove(11); // 맨 먼저 문제없음으로 끝낸 글을 나중에 바로 지우면 맨 위로 온다
        boardAdminService.deleteBoardByAdmin(keptThenDeleted.id());
        newestFirst.add(0, keptThenDeleted);

        Page<HandledReportDto> first = handled();
        Page<HandledReportDto> last = reportService.findHandledReports(PageRequest.of(1, 10));

        assertThat(first.getTotalElements()).isEqualTo(12);
        assertThat(last.getTotalElements()).isEqualTo(12);
        assertThat(first.getContent()).hasSize(10);
        assertThat(Stream.concat(first.stream(), last.stream()).map(h -> new ReportTarget(h.post().type(), h.post().commentId() == null ? h.post().boardId() : h.post().commentId())))
                .containsExactlyElementsOf(newestFirst);
        assertThat(first.getContent().get(0)).satisfies(h -> {
            assertThat(h.result()).isEqualTo(ReportResult.KEPT);
            assertThat(h.deletedByAdmin()).isTrue();
            assertThat(h.post().reportCount()).isOne();
            assertThat(h.handledAt()).isEqualTo(deletedAt(keptThenDeleted.id()));
        });
        assertThat(first.getContent().get(2)).satisfies(h -> {
            assertThat(h.post().content()).isEqualTo("본문");
            assertThat(h).extracting(HandledReportDto::result, HandledReportDto::deleted, HandledReportDto::deletedByAdmin).containsExactly(null, true, true);
            assertThat(h.post().reasons()).isEmpty();
            assertThat(h.post().reportCount()).isZero();
            assertThat(h.handledAt()).isEqualTo(deletedAt(h.post().boardId())).isEqualTo(h.post().lastReportedAt());
        });
    }

    private LocalDateTime deletedAt(Long id) {
        return jdbc.queryForObject("SELECT deleted_at FROM board WHERE board_id = ?", LocalDateTime.class, id);
    }

    @Test
    void 관리자가_지운_글을_되살리면_댓글과_함께_보이고_수정_시각과_신고_기록은_그대로다() {
        comment(null, "글과 함께 안 보이던 댓글");
        reportService.reportAsMember(board, spam(), me);
        reportService.resolve(board, ReportResult.DELETED);

        boardAdminService.restoreBoardByAdmin(boardId);

        assertThat(boardService.findBoard(boardId)).satisfies(b -> {
            assertThat(b.updatedAt()).isNull();
            assertThat(b.commentCount()).isOne();
        });
        assertThat(handled().getContent()).singleElement().satisfies(h -> {
            assertThat(h).extracting(HandledReportDto::result, HandledReportDto::deleted, HandledReportDto::deletedByAdmin, HandledReportDto::boardDeleted)
                    .containsExactly(ReportResult.DELETED, false, false, false);
            assertThat(h.post().reportCount()).isOne();
        });
        assertThat(reports().getContent()).isEmpty();

        boardAdminService.deleteBoardByAdmin(boardId); // 다시 지우면 다시 되살릴 수 있다
        assertThat(handled().getContent()).singleElement().satisfies(h -> assertThat(h.deletedByAdmin()).isTrue());
    }

    @Test
    void 쓴_사람이_지웠거나_이미_되살렸거나_없는_것은_되살리지_못한다() {
        Long byAuthor = comment(null, "쓴 사람이 지운 댓글");
        Long byAdmin = comment(null, "관리자가 지운 댓글");
        reportService.reportAsMember(ReportTarget.comment(byAuthor), spam(), me); // 쓴 사람이 지워도 신고의 결과는 "지움"이다
        commentService.softDeleteComment(byAuthor, "pw", author);
        commentService.deleteCommentByAdmin(byAdmin);
        commentService.restoreCommentByAdmin(byAdmin);
        assertThat(handled().getContent()).singleElement().satisfies(h -> // 신고 없이 지운 것은 되살리면 목록에서 빠진다
                assertThat(h).extracting(HandledReportDto::result, HandledReportDto::deleted, HandledReportDto::deletedByAdmin).containsExactly(ReportResult.DELETED, true, false));

        for (Long commentId : List.of(byAuthor, byAdmin)) {
            assertThatThrownBy(() -> commentService.restoreCommentByAdmin(commentId)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.NOT_RESTORABLE);
        }
        assertThat(boardService.findBoard(boardId).commentCount()).isOne();
        assertThatThrownBy(() -> boardAdminService.restoreBoardByAdmin(boardId)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.NOT_RESTORABLE); // 지운 적이 없다
        boardService.deleteBoard(boardId, "pw", author);
        assertThatThrownBy(() -> boardAdminService.restoreBoardByAdmin(boardId)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.NOT_RESTORABLE);
        assertThatThrownBy(() -> boardAdminService.restoreBoardByAdmin(0L)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        assertThatThrownBy(() -> commentService.restoreCommentByAdmin(0L)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.COMMENT_NOT_FOUND);
    }

    @Test
    void 지운_댓글을_되살리면_답글은_그대로이고_글이_지워져_있으면_글부터_되살려야_한다() {
        Long commentId = comment(null, "댓글");
        comment(commentId, "답글");
        commentService.deleteCommentByAdmin(commentId);
        boardAdminService.deleteBoardByAdmin(boardId);

        assertThatThrownBy(() -> commentService.restoreCommentByAdmin(commentId)).hasMessageContaining("글을 먼저 되살려 주세요")
                .extracting(ReportServiceTest::code).isEqualTo(ErrorCode.NOT_RESTORABLE);
        boardAdminService.restoreBoardByAdmin(boardId);
        assertThat(boardService.findBoard(boardId).commentCount()).isOne();
        commentService.restoreCommentByAdmin(commentId);

        assertThat(boardService.findBoard(boardId).commentCount()).isEqualTo(2);
        assertThat(commentCount()).isEqualTo(2);
    }

    /** 지금 보이는 댓글과 답글 수 */
    private long commentCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM comments WHERE board_id = ? AND deleted_at IS NULL", Long.class, boardId);
    }

    @Test
    void 동시에_여러_번_되살리거나_지우기와_겹쳐도_댓글_수가_맞는다() throws Exception {
        Long commentId = comment(null, "댓글");
        commentService.deleteCommentByAdmin(commentId);

        assertThat(runAtOnce(times(8, () -> commentService.restoreCommentByAdmin(commentId)))).hasSize(7).allMatch(ErrorCode.NOT_RESTORABLE::equals);
        assertThat(boardService.findBoard(boardId).commentCount()).isOne();

        List<Callable<Void>> mixed = times(8, () -> commentService.deleteCommentByAdmin(commentId));
        mixed.addAll(times(8, () -> commentService.restoreCommentByAdmin(commentId)));
        Collections.shuffle(mixed);
        assertThat(runAtOnce(mixed)).allMatch(code -> code == ErrorCode.NOT_RESTORABLE || code == ErrorCode.COMMENT_NOT_FOUND);
        assertThat(boardService.findBoard(boardId).commentCount()).isEqualTo(commentCount());

        boardAdminService.deleteBoardByAdmin(boardId);
        assertThat(runAtOnce(times(8, () -> boardAdminService.restoreBoardByAdmin(boardId)))).hasSize(7).allMatch(ErrorCode.NOT_RESTORABLE::equals);
    }

    @Test
    void 쓴_사람과_관리자가_함께_지우면_먼저_지운_쪽이_남는다() throws Exception {
        given(passwordEncoder.matches("pw", "hash")).willAnswer(call -> { // 쓴 사람의 비밀번호를 확인하는 사이 관리자가 지웠다
            inOtherThread(() -> boardAdminService.deleteBoardByAdmin(boardId));
            return true;
        });
        assertThatThrownBy(() -> boardService.deleteBoard(boardId, "pw", author)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        boardAdminService.restoreBoardByAdmin(boardId);

        willReturn(true).given(passwordEncoder).matches("pw", "hash");
        Future<?> admin = whileUncommitted(() -> boardService.deleteBoard(boardId, "pw", author), () -> boardAdminService.deleteBoardByAdmin(boardId));
        assertThatThrownBy(() -> admin.get(10, TimeUnit.SECONDS)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        assertThatThrownBy(() -> boardAdminService.restoreBoardByAdmin(boardId)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.NOT_RESTORABLE);
    }

    /** first를 하고 아직 커밋하지 않은 동안 second를 시작해, first의 커밋을 기다리게 한다 */
    private Future<?> whileUncommitted(Runnable first, Runnable second) {
        return transactionTemplate.execute(status -> {
            first.run();
            Future<?> waiting = CompletableFuture.runAsync(second);
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            return waiting;
        });
    }

    @Test
    void 석_달이_지나_완전히_지우는_사이에_되살린_글은_남는다() throws Exception {
        Long gone = newBoard("되살리기 전에 완전히 지운 글");
        for (Long id : List.of(boardId, gone)) {
            boardAdminService.deleteBoardByAdmin(id);
            jdbc.update("UPDATE board SET deleted_at = NOW(6) - INTERVAL 4 MONTH WHERE board_id = ?", id);
        }

        whileUncommitted(() -> boardAdminService.restoreBoardByAdmin(boardId), boardService::deleteOldSoftDeletedBoards).get(10, TimeUnit.SECONDS);

        assertThat(boardService.findBoard(boardId).boardTitle()).isEqualTo("제목");
        assertThatThrownBy(() -> boardAdminService.restoreBoardByAdmin(gone)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);

        boardAdminService.deleteBoardByAdmin(boardId);
        jdbc.update("UPDATE board SET deleted_at = NOW(6) - INTERVAL 4 MONTH WHERE board_id = ?", boardId);
        Future<?> late = whileUncommitted(boardService::deleteOldSoftDeletedBoards, () -> boardAdminService.restoreBoardByAdmin(boardId));
        assertThatThrownBy(() -> late.get(10, TimeUnit.SECONDS)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);
    }

    @Test
    void 댓글_신고를_지우기로_처리하면_댓글_수가_줄고_답글과_답글의_신고는_남는다() {
        Long commentId = comment(null, "댓글");
        Long replyId = comment(commentId, "답글");
        reportService.reportAsGuest(ReportTarget.comment(commentId), spam("a@test.com"), "1.1.1.1");
        reportService.reportAsGuest(ReportTarget.comment(replyId), spam("b@test.com"), "1.1.1.1");

        reportService.resolve(ReportTarget.comment(commentId), ReportResult.DELETED);

        assertThat(boardService.findBoard(boardId).commentCount()).isOne();
        assertThat(reports().getContent()).extracting(ReportedPostDto::commentId).containsExactly(replyId);
        verify(mailService, timeout(3000)).sendMail(eq("a@test.com"), anyString(), contains("신고하신 댓글이 지워졌습니다."));
        verify(mailService, after(300).never()).sendMail(eq("b@test.com"), anyString(), anyString());
    }

    @Test
    void 동시에_여러_번_처리해도_하나만_되고_메일은_한_통이다() throws Exception {
        reportService.reportAsGuest(board, spam("a@test.com"), "1.1.1.1");
        ReportTarget comment = ReportTarget.comment(comment(null, "댓글"));
        reportService.reportAsGuest(comment, spam("b@test.com"), "1.1.1.1");
        List<Callable<Void>> requests = times(4, () -> reportService.resolve(board, ReportResult.KEPT));
        requests.addAll(times(4, () -> reportService.resolve(comment, ReportResult.DELETED)));

        List<ErrorCode> errors = runAtOnce(requests);

        assertThat(errors).hasSize(6).containsOnly(ErrorCode.REPORT_ALREADY_RESOLVED, ErrorCode.COMMENT_NOT_FOUND);
        assertThat(boardService.findBoard(boardId).commentCount()).isZero();
        verify(mailService, after(500).times(1)).sendMail(eq("a@test.com"), anyString(), anyString());
        verify(mailService).sendMail(eq("b@test.com"), anyString(), anyString());
    }

    @Test
    void 신고된_적이_없거나_이미_처리한_것은_지우기로도_처리할_수_없다() {
        assertThatThrownBy(() -> reportService.resolve(board, ReportResult.DELETED)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.REPORT_ALREADY_RESOLVED);
        reportService.reportAsMember(board, spam(), me);
        reportService.resolve(board, ReportResult.KEPT);

        // 다른 창에서 "문제없음"으로 처리했는데 옛 화면에서 지우기를 눌렀다
        assertThatThrownBy(() -> reportService.resolve(board, ReportResult.DELETED)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.REPORT_ALREADY_RESOLVED);
        assertThat(boardService.findBoard(boardId)).isNotNull();
    }

    @Test
    void 작성자가_지우거나_관리자가_글_화면에서_지워도_신고가_끝나고_결과를_알린다() {
        Long byAuthor = comment(null, "작성자가 지울 댓글");
        Long byAdmin = comment(null, "관리자가 지울 댓글");
        Long onBoard = comment(null, "글과 함께 안 보이게 될 댓글");
        Long adminBoard = newBoard("관리자가 지울 글");
        reportService.reportAsGuest(ReportTarget.comment(byAuthor), spam("1@test.com"), "1.1.1.1");
        reportService.reportAsGuest(ReportTarget.comment(byAdmin), spam("2@test.com"), "1.1.1.1");
        reportService.reportAsGuest(ReportTarget.comment(onBoard), spam("3@test.com"), "1.1.1.1");
        reportService.reportAsGuest(board, spam("4@test.com"), "1.1.1.1");
        reportService.reportAsGuest(ReportTarget.board(adminBoard), spam("5@test.com"), "1.1.1.1");

        commentService.softDeleteComment(byAuthor, "pw", author);
        commentService.deleteCommentByAdmin(byAdmin);
        assertThat(reports().getTotalElements()).isEqualTo(3);
        assertThatThrownBy(() -> boardService.deleteBoard(boardId, "wrong", author)).extracting(ReportServiceTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThat(reports().getTotalElements()).isEqualTo(3); // 비밀번호가 틀려 지우지 못했으면 그대로
        boardService.deleteBoard(boardId, "pw", author);
        boardAdminService.deleteBoardByAdmin(adminBoard);

        assertThat(reports().getContent()).isEmpty();
        assertThat(count("result = 'DELETED' AND email IS NULL")).isEqualTo(5);
        for (int i = 1; i <= 5; i++) {
            verify(mailService, timeout(3000)).sendMail(eq(i + "@test.com"), anyString(), contains("지워졌습니다"));
        }
    }

    @Test
    void 신고하는_사이에_글이_지워져도_처리하지_않은_신고가_남지_않는다() throws Exception {
        Long commentId = comment(null, "댓글");
        List<Callable<Void>> requests = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            String ip = "1.1.1." + i;
            requests.addAll(times(1, () -> reportService.reportAsGuest(board, spam(), ip)));
            requests.addAll(times(1, () -> reportService.reportAsGuest(ReportTarget.comment(commentId), spam(), ip)));
        }
        requests.add(6, () -> {
            boardAdminService.deleteBoardByAdmin(boardId);
            return null;
        });

        assertThat(runAtOnce(requests)).allMatch(ErrorCode.BOARD_NOT_FOUND::equals);

        assertThat(count("resolved_at IS NULL")).isZero();
    }

    /** 지우는 트랜잭션이 글을 읽은 뒤 글 행을 잠그기 전에 커밋된 신고. 그 트랜잭션의 스냅샷에는 보이지 않는다 */
    @Test
    void 작성자가_글을_지우며_비밀번호를_확인하는_사이에_들어온_댓글_신고도_끝난다() {
        Long before = comment(null, "전부터 있던 댓글");
        given(passwordEncoder.matches("pw", "hash")).willAnswer(call -> {
            inOtherThread(() -> reportCommentAndNewReply(before));
            return true;
        });

        boardService.deleteBoard(boardId, "pw", author);

        assertBothClosed();
    }

    @Test
    void 관리자가_글을_지우는_사이에_들어온_댓글_신고도_끝난다() {
        Long before = comment(null, "전부터 있던 댓글");

        transactionTemplate.executeWithoutResult(status -> {
            boardService.findBoard(boardId);
            inOtherThread(() -> reportCommentAndNewReply(before));
            boardAdminService.deleteBoardByAdmin(boardId);
        });

        assertBothClosed();
    }

    private void reportCommentAndNewReply(Long commentId) {
        reportService.reportAsGuest(ReportTarget.comment(commentId), spam("a@test.com"), "1.1.1.1");
        reportService.reportAsGuest(ReportTarget.comment(comment(commentId, "방금 단 답글")), spam("b@test.com"), "1.1.1.1");
    }

    private void assertBothClosed() {
        assertThat(count("result = 'DELETED' AND email IS NULL")).isEqualTo(2);
        assertThat(count("resolved_at IS NULL")).isZero();
        for (String to : List.of("a@test.com", "b@test.com")) { // 기다리지 않으면 늦게 나간 메일이 다음 테스트에서 세어진다
            verify(mailService, timeout(3000)).sendMail(eq(to), anyString(), contains("신고하신 댓글이 지워졌습니다."));
        }
    }

    private static void inOtherThread(Runnable work) {
        CompletableFuture.runAsync(work).orTimeout(20, TimeUnit.SECONDS).join();
    }

    @Test
    void 메일이_실패해도_처리는_남고_이메일은_지우고_로그에_주소가_없다(CapturedOutput output) {
        willThrow(new MailSendException("secret@test.com 로 보내지 못함")).given(mailService).sendMail(eq("secret@test.com"), anyString(), anyString());
        reportService.reportAsGuest(board, new ReportRequestDto(ReportReason.OTHER, "로그에 없어야 할 내용", "secret@test.com"), "1.1.1.1");
        reportService.reportAsGuest(board, spam("other@test.com"), "2.2.2.2");

        reportService.resolve(board, ReportResult.DELETED);

        verify(mailService, timeout(3000)).sendMail(eq("secret@test.com"), anyString(), anyString());
        verify(mailService, timeout(3000)).sendMail(eq("other@test.com"), anyString(), anyString()); // 하나가 실패해도 나머지는 보낸다
        assertThat(count("result = 'DELETED' AND email IS NULL")).isEqualTo(2);
        assertThat(output.toString()).contains("신고 처리").contains("신고 결과 메일 발송 실패")
                .doesNotContain("secret@test.com").doesNotContain("로그에 없어야 할 내용").doesNotContain("1.1.1.1");
        assertThat(new ReportRequestDto(ReportReason.OTHER, "내용", "secret@test.com").toString()).doesNotContain("secret").doesNotContain("내용");
    }

    @Test
    void 남의_주소로_신고하고_글을_지우기를_되풀이해도_한_주소에는_하루_열_통까지만_보낸다() {
        for (int i = 0; i < 12; i++) {
            Long id = newBoard("글 " + i);
            reportService.reportAsGuest(ReportTarget.board(id), spam("victim@test.com"), "10.9.0." + i);
            boardService.deleteBoard(id, "pw", author);
        }

        verify(mailService, after(500).times(10)).sendMail(eq("victim@test.com"), anyString(), anyString());
        assertThat(count("result = 'DELETED' AND email IS NULL")).isEqualTo(12);
        assertThat(counts.keySet()).anyMatch(key -> key.startsWith("REPORT_MAIL:")).noneMatch(key -> key.contains("victim")); // 주소를 남기지 않는다
    }

    @Test
    void 처리가_되돌려지면_메일을_보내지_않는다() {
        reportService.reportAsGuest(board, spam("a@test.com"), "1.1.1.1");
        jdbc.execute("ALTER TABLE report ADD CONSTRAINT ck_test_fail CHECK (result IS NULL)");
        try {
            assertThatThrownBy(() -> reportService.resolve(board, ReportResult.DELETED)).isNotNull();
        } finally {
            jdbc.execute("ALTER TABLE report DROP CONSTRAINT ck_test_fail");
        }

        assertThat(boardService.findBoard(boardId)).isNotNull();
        assertThat(count("resolved_at IS NULL AND email = 'a@test.com'")).isOne();
        verify(mailService, after(300).never()).sendMail(anyString(), anyString(), anyString());
    }

    @Test
    void 글이_완전히_지워지면_글과_댓글과_답글의_신고도_지워진다() {
        Long commentId = comment(null, "댓글");
        Long replyId = comment(commentId, "답글");
        Long kept = newBoard("남는 글");
        for (ReportTarget target : List.of(board, ReportTarget.comment(commentId), ReportTarget.comment(replyId), ReportTarget.board(kept))) {
            reportService.reportAsMember(target, spam(), me);
        }
        jdbc.update("UPDATE board SET deleted_at = NOW(6) - INTERVAL 4 MONTH WHERE board_id = ?", boardId);

        boardService.deleteOldSoftDeletedBoards();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM board WHERE board_id = ?", Integer.class, boardId)).isZero();
        assertThat(jdbc.queryForList("SELECT board_id FROM report", Long.class)).containsExactly(kept);
    }

    @Test
    void 대상이_없거나_둘인_신고와_결과만_있는_신고는_DB가_막는다() {
        Long commentId = comment(null, "댓글");
        for (String values : List.of("NULL, NULL, NULL", boardId + ", " + commentId + ", NULL", boardId + ", NULL, 'KEPT'")) {
            assertThatThrownBy(() -> jdbc.update("INSERT INTO report (board_id, comment_id, result, reason, created_at) VALUES (" + values + ", 'SPAM', NOW(6))"))
                    .hasMessageContaining("ck_report");
        }
        verify(mailService, never()).sendMail(anyString(), anyString(), anyString());
    }
}
