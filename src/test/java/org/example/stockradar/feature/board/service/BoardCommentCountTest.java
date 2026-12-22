package org.example.stockradar.feature.board.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.CommentDeleteRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/**
 * 댓글 수와 게시글 수정 시각 (#107). 실제 MySQL에서 서비스 트랜잭션이 커밋되도록 테스트 트랜잭션을 끈다.
 * 클래스 안의 테스트는 각자 회원·게시글을 새로 만들어 서로 영향을 주지 않는다.
 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BoardService.class, CommentService.class, BoardWriteGuard.class})
class BoardCommentCountTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0");

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean RedisRateLimiter rateLimiter; // 비회원 제한·비밀번호 실패 횟수 (BoardWriteGuard)

    @Autowired BoardService boardService;
    @Autowired CommentService commentService;
    @Autowired BoardRepository boardRepository;
    @Autowired CommentRepository commentRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired TransactionTemplate tx;

    private String newMember() {
        String memberId = UUID.randomUUID() + "@test.com";
        memberRepository.save(new Member(memberId, "pw", memberId.substring(0, 12), null, Role.MEMBER));
        return memberId;
    }

    private Long newBoard(String memberId) {
        return boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
    }

    private void comment(Long boardId, String memberId) {
        commentService.insertComment(CommentRequestDto.builder().boardId(boardId).content("댓글").build(), memberId);
    }

    private Board board(Long boardId) {
        return boardRepository.findById(boardId).orElseThrow();
    }

    @Test
    void 댓글을_달면_댓글_수만_오르고_게시글_수정_시각은_생기지_않는다() {
        String memberId = newMember();
        Long boardId = newBoard(memberId);

        comment(boardId, memberId);

        assertThat(board(boardId).getCommentCount()).isEqualTo(1L);
        assertThat(board(boardId).getUpdatedAt()).isNull();
    }

    @Test
    void 댓글을_지우면_댓글_수만_내려가고_게시글_수정_시각은_생기지_않는다() {
        String memberId = newMember();
        Long boardId = newBoard(memberId);
        comment(boardId, memberId);
        Long commentId = commentRepository.findByBoardBoardIdAndDeletedAtIsNull(boardId, PageRequest.of(0, 10))
                .getContent().get(0).getCommentId();
        given(passwordEncoder.matches(any(), any())).willReturn(true);

        boolean deleted = commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, "pw"), memberId);

        assertThat(deleted).isTrue();
        assertThat(commentRepository.findById(commentId).orElseThrow().getDeletedAt()).isNotNull(); // 삭제가 실제로 저장된다
        assertThat(board(boardId).getCommentCount()).isZero();
        assertThat(board(boardId).getUpdatedAt()).isNull();
    }

    @Test
    void 이미_지운_댓글은_다시_지울_수_없고_댓글_수도_그대로다() {
        String memberId = newMember();
        Long boardId = newBoard(memberId);
        comment(boardId, memberId);
        comment(boardId, memberId);
        Long commentId = commentRepository.findByBoardBoardIdAndDeletedAtIsNull(boardId, PageRequest.of(0, 10))
                .getContent().get(0).getCommentId();
        given(passwordEncoder.matches(any(), any())).willReturn(true);
        commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, "pw"), memberId);

        assertThatThrownBy(() -> commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, "pw"), memberId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.COMMENT_NOT_FOUND);
        assertThat(board(boardId).getCommentCount()).isEqualTo(1L);
    }

    @Test
    void 관리자가_남의_댓글을_지우면_비밀번호_없이_지워지고_댓글_수가_준다() {
        String memberId = newMember();
        Long boardId = newBoard(memberId);
        comment(boardId, memberId);
        Long commentId = commentRepository.findByBoardBoardIdAndDeletedAtIsNull(boardId, PageRequest.of(0, 10))
                .getContent().get(0).getCommentId();

        commentService.deleteCommentByAdmin(commentId);

        assertThat(commentRepository.findById(commentId).orElseThrow().getDeletedAt()).isNotNull();
        assertThat(board(boardId).getCommentCount()).isZero();
        assertThatThrownBy(() -> commentService.deleteCommentByAdmin(commentId))
                .extracting("errorCode").isEqualTo(ErrorCode.COMMENT_NOT_FOUND);
        assertThat(board(boardId).getCommentCount()).isZero();
    }

    @Test
    void 관리자가_남의_글을_지우면_목록에서_사라지고_다시_지울_수_없다() {
        Long boardId = newBoard(newMember());

        boardService.deleteBoardByAdmin(boardId);

        assertThat(board(boardId).getDeletedAt()).isNotNull();
        assertThatThrownBy(() -> boardService.findBoard(boardId)).extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        assertThatThrownBy(() -> boardService.deleteBoardByAdmin(boardId)).extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
    }

    // --- 관리자 삭제와 동시에 일어나는 일 (#205 검수) ---

    @Test
    void 작성자가_고치는_사이_관리자가_지운_글은_되살아나지_않는다() {
        String memberId = newMember();
        Long boardId = newBoard(memberId);

        tx.executeWithoutResult(status -> {
            boardRepository.findByBoardIdAndDeletedAtIsNull(boardId).orElseThrow(); // 작성자의 수정이 먼저 글을 읽었다
            CompletableFuture.runAsync(() -> boardService.deleteBoardByAdmin(boardId)).join(); // 그사이 관리자가 지우고 커밋
            boardService.updateBoard(boardId, new BoardRequestDto("바꾼 제목", "바꾼 내용"), memberId);
        });

        assertThat(board(boardId).getDeletedAt()).isNotNull();
    }

    @Test
    void 지운_글의_댓글은_볼_수_없다() {
        String memberId = newMember();
        Long boardId = newBoard(memberId);
        comment(boardId, memberId);

        boardService.deleteBoardByAdmin(boardId);

        assertThatThrownBy(() -> commentService.getComments(boardId, PageRequest.of(0, 10), null))
                .extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        assertThatThrownBy(() -> commentService.getComments(-1L, PageRequest.of(0, 10), null))
                .extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
    }

    @Test
    void 관리자와_작성자가_같은_댓글을_동시에_지워도_댓글_수는_한_번만_준다() throws Exception {
        String memberId = newMember();
        Long boardId = newBoard(memberId);
        comment(boardId, memberId);
        comment(boardId, memberId);
        Long commentId = commentRepository.findByBoardBoardIdAndDeletedAtIsNull(boardId, PageRequest.of(0, 10))
                .getContent().get(0).getCommentId();
        given(passwordEncoder.matches(any(), any())).willReturn(true);
        AtomicReference<CompletableFuture<Boolean>> byAuthor = new AtomicReference<>();

        tx.executeWithoutResult(status -> {
            commentService.deleteCommentByAdmin(commentId); // 관리자가 지웠고 아직 커밋 전
            byAuthor.set(CompletableFuture.supplyAsync(
                    () -> commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, "pw"), memberId)));
            sleep(500); // 작성자 쪽이 댓글을 읽고 관리자의 커밋을 기다리게 한다
        });

        assertThatThrownBy(() -> byAuthor.get().get(10, TimeUnit.SECONDS))
                .hasCauseInstanceOf(BusinessException.class)
                .cause().extracting("errorCode").isEqualTo(ErrorCode.COMMENT_NOT_FOUND);
        assertThat(board(boardId).getCommentCount()).isEqualTo(1L);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void 지운_게시글에는_댓글을_달_수_없다() {
        String memberId = newMember();
        Long boardId = newBoard(memberId);
        given(passwordEncoder.matches(any(), any())).willReturn(true);
        boardService.deleteBoard(boardId, "pw", memberId);

        assertThatThrownBy(() -> comment(boardId, memberId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        assertThat(board(boardId).getCommentCount()).isZero();
    }

    @Test
    void 동시에_댓글을_달아도_댓글_수가_맞다() throws Exception {
        String memberId = newMember();
        Long boardId = newBoard(memberId);
        int requests = 20;

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Void>> comments = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                comments.add(() -> {
                    comment(boardId, memberId);
                    return null;
                });
            }
            for (Future<Void> f : pool.invokeAll(comments)) {
                f.get(); // 예외가 있으면 여기서 실패
            }
        } finally {
            pool.shutdown();
        }

        assertThat(board(boardId).getCommentCount()).isEqualTo(requests);
    }
}
