package org.example.stockradar.feature.board.service;

import jakarta.persistence.EntityManagerFactory;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.CommentDeleteRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.dto.CommentResponseDto;
import org.example.stockradar.feature.board.image.BoardImageLinker;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** 답글 (#259). 잠금과 외래 키까지 보도록 실제 MySQL에서 커밋한다. 테스트마다 회원과 글을 새로 만든다 */
@Testcontainers
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.properties.hibernate.generate_statistics=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BoardService.class, BoardImageLinker.class, ReportCloser.class, CommentService.class, BoardWriteGuard.class})
class CommentReplyTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean RedisRateLimiter rateLimiter;

    @Autowired BoardService boardService;
    @Autowired CommentService commentService;
    @Autowired BoardRepository boardRepository;
    @Autowired CommentRepository commentRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;

    private String me;
    private Long boardId;

    @BeforeEach
    void setUp() {
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any(Duration.class))).willReturn(true);
        given(passwordEncoder.encode(any())).willReturn("hash");
        me = newMember();
        boardId = newBoard();
    }

    private String newMember() {
        String memberId = UUID.randomUUID() + "@test.com";
        memberRepository.save(new Member(memberId, "pw", memberId.substring(0, 12), null, Role.MEMBER));
        return memberId;
    }

    private Long newBoard() {
        return boardService.saveBoard(new BoardRequestDto("제목", "내용"), me).getBoardId();
    }

    private Long comment(String content) {
        return reply(null, content);
    }

    private Long reply(Long parentId, String content) {
        return commentService.insertComment(CommentRequestDto.builder().boardId(boardId).parentId(parentId).content(content).build(), me);
    }

    private Long guestReply(Long parentId, String content) {
        return commentService.insertGuestComment(CommentRequestDto.builder().boardId(boardId).parentId(parentId).content(content)
                .guestNickname("손님").guestPassword("1234").build(), "5.6.7.8");
    }

    private Page<CommentResponseDto> list(int page) {
        return commentService.getComments(boardId, PageRequest.of(page, 10), me);
    }

    /** 저장된 댓글 수가 지우지 않은 댓글과 답글의 수와 같은지도 함께 본다 */
    private void assertCount(int expected) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM comments WHERE board_id = ? AND deleted_at IS NULL", Integer.class, boardId)).isEqualTo(expected);
        assertThat(boardRepository.findById(boardId).orElseThrow().getCommentCount()).isEqualTo(expected);
    }

    private static ErrorCode code(Throwable e) {
        return ((BusinessException) e).getErrorCode();
    }

    @Test
    void 댓글과_답글을_오래된_순으로_묶어_준다() {
        Long first = comment("첫째");
        Long second = comment("둘째");
        reply(first, "첫째의 답글 1");
        guestReply(first, "첫째의 답글 2");
        // 같은 시각이면 번호 순
        jdbc.update("UPDATE comments SET created_at = '2026-01-01' WHERE board_id = ?", boardId);

        List<CommentResponseDto> comments = list(0).getContent();

        assertThat(comments).extracting(CommentResponseDto::getCommentId).containsExactly(first, second);
        assertThat(comments.get(0).getReplies()).extracting(CommentResponseDto::getContent).containsExactly("첫째의 답글 1", "첫째의 답글 2");
        assertThat(comments.get(0).getReplies()).extracting(CommentResponseDto::isMine).containsExactly(true, false);
        assertThat(comments.get(0).getReplies().get(1).getNickname()).isEqualTo("손님");
        assertThat(comments.get(0).getReplies().get(1).isGuest()).isTrue();
        assertThat(comments.get(1).getReplies()).isEmpty();
        assertThat(list(0).getTotalElements()).isEqualTo(2);
        assertCount(4);
        assertThat(boardRepository.findById(boardId).orElseThrow().getUpdatedAt()).isNull();
    }

    @Test
    void 글을_쓴_회원의_댓글만_글쓴이다() {
        Long first = comment("글쓴이의 댓글");
        reply(first, "글쓴이의 답글");
        guestReply(first, "비회원의 답글");
        me = newMember();
        comment("다른 회원의 댓글");

        List<CommentResponseDto> comments = list(0).getContent();
        assertThat(comments).extracting(CommentResponseDto::isPostWriter).containsExactly(true, false);
        assertThat(comments.get(0).getReplies()).extracting(CommentResponseDto::isPostWriter).containsExactly(true, false);

        // 탈퇴하면 글과 댓글의 회원이 모두 빈다. 둘 다 비었다고 같은 사람은 아니다
        jdbc.update("UPDATE board SET member_code = NULL WHERE board_id = ?", boardId);
        jdbc.update("UPDATE comments SET member_id = NULL WHERE board_id = ?", boardId);
        assertThat(list(0).getContent()).extracting(CommentResponseDto::isPostWriter).containsExactly(false, false);
    }

    @Test
    void 다른_글의_댓글과_답글과_지웠거나_없는_댓글에는_답글을_쓸_수_없다() {
        Long parent = comment("댓글");
        Long reply = reply(parent, "답글");
        Long gone = comment("지울 댓글");
        commentService.deleteCommentByAdmin(gone);
        Long myBoard = boardId;
        boardId = newBoard();
        Long otherBoards = comment("다른 글의 댓글");
        boardId = myBoard;

        for (Long parentId : List.of(otherBoards, reply, gone, -1L)) {
            assertThatThrownBy(() -> reply(parentId, "안 됨")).extracting(CommentReplyTest::code).isEqualTo(ErrorCode.REPLY_NOT_ALLOWED);
            assertThatThrownBy(() -> guestReply(parentId, "안 됨")).extracting(CommentReplyTest::code).isEqualTo(ErrorCode.REPLY_NOT_ALLOWED);
        }
        verify(rateLimiter, never()).tryAcquire(anyString(), anyInt(), any()); // 거절한 답글은 횟수 제한에 들어가지 않는다
        assertCount(2);
    }

    @Test
    void 비회원_답글도_링크를_막고_횟수를_센다() {
        Long parent = comment("댓글");

        assertThatThrownBy(() -> guestReply(parent, "https://example.com")).extracting(CommentReplyTest::code).isEqualTo(ErrorCode.GUEST_LINK_NOT_ALLOWED);
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any(Duration.class))).willReturn(false);
        assertThatThrownBy(() -> guestReply(parent, "답글")).extracting(CommentReplyTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        assertCount(1);
    }

    @Test
    void 지운_댓글은_답글이_남아_있을_때만_내용과_작성자_없이_자리를_남긴다() {
        Long parent = guestReply(null, "비밀 내용");
        Long reply1 = reply(parent, "답글 1");
        Long reply2 = reply(parent, "답글 2");
        commentService.deleteCommentByAdmin(parent);
        assertCount(2); // 부모를 지우면 1만 준다

        CommentResponseDto place = list(0).getContent().get(0);
        assertThat(place.isDeleted()).isTrue();
        assertThat(place.getContent()).isEmpty();
        assertThat(place.getNickname()).isEmpty();
        assertThat(place.isGuest()).isFalse();
        assertThat(place.isMine()).isFalse();
        assertThat(place.toString()).doesNotContain("비밀 내용", "손님");
        assertThat(place.getReplies()).extracting(CommentResponseDto::getContent).containsExactly("답글 1", "답글 2");

        commentService.deleteCommentByAdmin(reply1);
        assertThat(list(0).getContent().get(0).getReplies()).extracting(CommentResponseDto::getContent).containsExactly("답글 2");
        assertThat(list(0).getTotalElements()).isOne();

        commentService.deleteCommentByAdmin(reply2);
        assertThat(list(0).getContent()).isEmpty();
        assertThat(list(0).getTotalElements()).isZero();
        assertCount(0);
    }

    @Test
    void 답글이_없는_댓글을_지우면_목록에서_빠진다() {
        Long parent = comment("댓글");
        commentService.deleteCommentByAdmin(parent);

        assertThat(list(0).getContent()).isEmpty();
        assertCount(0);
    }

    @Test
    void 쪽은_답글을_빼고_보이는_댓글로_나누고_새_댓글이_있는_쪽을_안다() {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            ids.add(comment("댓글 " + i));
        }
        reply(ids.get(0), "답글");
        assertThat(list(0).getContent()).hasSize(10);
        assertThat(list(1).getContent()).extracting(CommentResponseDto::getCommentId).containsExactly(ids.get(10));
        assertThat(list(0).getTotalPages()).isEqualTo(2);
        assertThat(commentService.findPage(ids.get(10), 10)).isOne();
        assertThat(commentService.findPage(ids.get(9), 10)).isZero();

        commentService.deleteCommentByAdmin(ids.get(0)); // 답글이 있어 자리가 남는다
        assertThat(commentService.findPage(ids.get(10), 10)).isOne();
        commentService.deleteCommentByAdmin(ids.get(1)); // 목록에서 빠진다
        assertThat(commentService.findPage(ids.get(10), 10)).isZero();
        assertThat(list(0).getTotalPages()).isOne();
    }

    @Test
    void 목록을_읽는_쿼리_수는_댓글과_답글이_늘어도_같다() {
        Statistics statistics = emf.unwrap(SessionFactory.class).getStatistics();
        // 뒤쪽까지 있어 개수를 세는 쿼리도 나가게 11개로 맞춘다
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            ids.add(comment("댓글"));
        }
        reply(ids.get(0), "답글");
        statistics.clear();
        list(0);
        long before = statistics.getPrepareStatementCount();

        for (Long id : ids) {
            me = newMember(); // 작성자가 모두 달라도
            reply(id, "답글");
            reply(id, "답글");
        }
        statistics.clear();
        assertThat(list(0).getContent()).allSatisfy(c -> assertThat(c.getReplies()).hasSizeGreaterThanOrEqualTo(2));

        assertThat(statistics.getPrepareStatementCount()).isEqualTo(before);
    }

    @Test
    void 부모를_지우는_중이면_답글은_기다렸다가_거절된다() {
        Long parent = comment("댓글");
        AtomicReference<CompletableFuture<Long>> reply = new AtomicReference<>();

        tx.executeWithoutResult(status -> {
            commentService.deleteCommentByAdmin(parent); // 지웠고 아직 커밋 전
            reply.set(CompletableFuture.supplyAsync(() -> reply(parent, "답글")));
            sleep(500); // 답글 쪽이 부모를 읽고 글 행을 기다리게 한다
        });

        assertThatThrownBy(() -> reply.get().get(10, TimeUnit.SECONDS)).cause().extracting(CommentReplyTest::code).isEqualTo(ErrorCode.REPLY_NOT_ALLOWED);
        assertCount(0);
    }

    @Test
    void 답글을_쓰는_중이면_부모_삭제는_기다렸다가_자리를_남긴다() throws Exception {
        Long parent = comment("댓글");
        Long other = comment("다른 댓글");
        AtomicReference<CompletableFuture<Void>> delete = new AtomicReference<>();

        tx.executeWithoutResult(status -> {
            reply(other, "답글"); // 글 행을 잠갔고 parent는 아직 잠그지 않았다
            delete.set(CompletableFuture.runAsync(() -> commentService.deleteCommentByAdmin(parent)));
            sleep(500);
            reply(parent, "답글"); // 삭제가 댓글을 먼저 잠그고 글 행을 기다리면 여기서 교착이 난다
        });
        delete.get().get(10, TimeUnit.SECONDS);

        assertThat(list(0).getContent().get(0).isDeleted()).isTrue();
        assertThat(list(0).getContent().get(0).getReplies()).hasSize(1);
        assertCount(3);
    }

    @Test
    void 답글_쓰기와_부모_삭제가_한꺼번에_몰려도_멈추지_않고_수가_맞다() throws Exception {
        given(passwordEncoder.matches(any(), any())).willReturn(true);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            for (int round = 0; round < 10; round++) {
                Long parent = comment("댓글");
                List<Callable<Object>> requests = new ArrayList<>();
                for (int i = 0; i < 6; i++) {
                    requests.add(() -> reply(parent, "답글"));
                }
                requests.add(2, () -> {
                    commentService.softDeleteComment(new CommentDeleteRequestDto(parent, "pw"), me);
                    return null;
                });
                requests.add(4, () -> {
                    commentService.deleteCommentByAdmin(parent);
                    return null;
                });
                for (Future<Object> f : pool.invokeAll(requests)) {
                    try {
                        f.get();
                    } catch (ExecutionException e) { // 늦은 쪽은 정해진 이유로만 거절된다. 데드락이면 다른 예외가 온다
                        assertThat(e.getCause()).isInstanceOf(BusinessException.class);
                        assertThat(code(e.getCause())).isIn(ErrorCode.REPLY_NOT_ALLOWED, ErrorCode.COMMENT_NOT_FOUND);
                    }
                }
            }
        } finally {
            pool.shutdown();
        }

        assertCount(jdbc.queryForObject("SELECT COUNT(*) FROM comments WHERE board_id = ? AND parent_id IS NOT NULL", Integer.class, boardId));
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void 답글이_있는_글도_석_달_뒤_완전히_지워진다() {
        Long parent = comment("댓글");
        reply(parent, "답글");
        Long gone = comment("지운 댓글");
        reply(gone, "남은 답글");
        commentService.deleteCommentByAdmin(gone);
        Long kept = boardId;
        boardId = newBoard();
        reply(comment("다른 글의 댓글"), "다른 글의 답글");
        jdbc.update("UPDATE board SET deleted_at = NOW(6) - INTERVAL 4 MONTH WHERE board_id = ?", kept);

        boardService.deleteOldSoftDeletedBoards();

        assertThat(boardRepository.findById(kept)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM comments WHERE board_id = ?", Integer.class, kept)).isZero();
        assertCount(2);
    }

    @Test
    void 관리자는_답글의_작성_IP도_보고_석_달이_지나면_지워진다() {
        Long reply = guestReply(comment("댓글"), "답글");
        assertThat(commentService.findGuestIp(reply)).isEqualTo("5.6.7.8");

        jdbc.update("UPDATE comments SET created_at = NOW(6) - INTERVAL 4 MONTH WHERE comment_id = ?", reply);
        tx.executeWithoutResult(status -> commentRepository.clearGuestIpBefore(java.time.LocalDateTime.now().minusMonths(3)));

        assertThat(commentService.findGuestIp(reply)).isNull();
    }
}
