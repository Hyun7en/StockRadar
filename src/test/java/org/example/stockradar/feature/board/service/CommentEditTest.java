package org.example.stockradar.feature.board.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.CommentDeleteRequestDto;
import org.example.stockradar.feature.board.dto.CommentEditRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.dto.CommentResponseDto;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.example.stockradar.feature.board.entity.Comments;
import org.example.stockradar.feature.board.image.BoardImageLinker;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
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

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** 댓글과 답글 고치기 (#344). 겹치는 삭제까지 보도록 실제 MySQL에서 커밋한다 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BoardService.class, BoardImageLinker.class, ReportCloser.class, CommentService.class, BoardWriteGuard.class})
class CommentEditTest {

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

    private String me;
    private Long boardId;

    @BeforeEach
    void setUp() {
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any())).willReturn(true);
        given(passwordEncoder.encode(any())).willReturn("hash");
        given(passwordEncoder.matches("1234", "hash")).willReturn(true);
        me = newMember();
        boardId = boardService.saveBoard(new BoardRequestDto("제목", "내용"), me).getBoardId();
    }

    private String newMember() {
        String memberId = UUID.randomUUID() + "@test.com";
        memberRepository.save(new Member(memberId, "hash", memberId.substring(0, 12), null, Role.MEMBER));
        return memberId;
    }

    private Long mine(Long parentId) {
        return commentService.insertComment(CommentRequestDto.builder().boardId(boardId).parentId(parentId).content("처음").build(), me);
    }

    private Long guests() {
        return commentService.insertGuestComment(CommentRequestDto.builder().boardId(boardId).content("처음")
                .guestNickname("손님").guestPassword("1234").build(), "5.6.7.8");
    }

    private void edit(Long commentId, String content, String guestPassword, String memberId) {
        commentService.editComment(commentId, new CommentEditRequestDto(content, guestPassword, null), memberId);
    }

    private void assertRejected(ErrorCode code, Long commentId, String content, String guestPassword, String memberId) {
        assertThatThrownBy(() -> edit(commentId, content, guestPassword, memberId))
                .isInstanceOf(BusinessException.class).extracting("errorCode").isEqualTo(code);
        assertUntouched(commentId);
    }

    private void assertUntouched(Long commentId) {
        assertThat(comment(commentId).getContent()).isEqualTo("처음");
        assertThat(comment(commentId).getUpdatedAt()).isNull();
    }

    private Comments comment(Long commentId) {
        return commentRepository.findById(commentId).orElseThrow();
    }

    private List<CommentResponseDto> list() {
        return commentService.getComments(boardId, PageRequest.of(0, 10), me).getContent();
    }

    @Test
    void 쓴_사람이_고치면_내용과_수정_시각만_바뀌고_순서와_수는_그대로다() {
        Long first = mine(null);
        Long reply = mine(first);
        Long last = mine(null);
        LocalDateTime createdAt = comment(first).getCreatedAt();

        edit(first, "고친 댓글", null, me);
        edit(reply, "고친 답글", null, me);

        assertThat(list()).extracting(CommentResponseDto::getCommentId).containsExactly(first, last);
        assertThat(list()).extracting(CommentResponseDto::getContent).containsExactly("고친 댓글", "처음");
        assertThat(list().get(0).getCreatedAt()).isEqualTo(createdAt);
        assertThat(list().get(0).getUpdatedAt()).isAfterOrEqualTo(createdAt);
        assertThat(list().get(1).getUpdatedAt()).isNull();
        assertThat(list().get(0).getReplies()).singleElement().satisfies(r -> {
            assertThat(r.getContent()).isEqualTo("고친 답글");
            assertThat(r.getUpdatedAt()).isNotNull();
        });
        assertThat(boardRepository.findById(boardId).orElseThrow().getCommentCount()).isEqualTo(3L);
        assertThat(boardRepository.findById(boardId).orElseThrow().getUpdatedAt()).isNull(); // 글을 고친 것이 아니다
    }

    @Test
    void 남의_댓글과_탈퇴한_회원의_댓글은_아무도_고칠_수_없다() {
        Long commentId = mine(null);

        assertRejected(ErrorCode.NOT_AUTHOR, commentId, "고침", "1234", newMember());
        assertRejected(ErrorCode.UNAUTHORIZED, commentId, "고침", "1234", null);

        jdbc.update("UPDATE comments SET member_id = NULL WHERE comment_id = ?", commentId);
        assertRejected(ErrorCode.NOT_AUTHOR, commentId, "고침", null, me);
        assertRejected(ErrorCode.UNAUTHORIZED, commentId, "고침", null, null);
    }

    @Test
    void 비회원_댓글은_로그인과_관계없이_댓글_비밀번호로만_고치고_링크를_넣을_수_없다() {
        Long commentId = guests();

        assertRejected(ErrorCode.PASSWORD_MISMATCH, commentId, "고침", "9999", null);
        assertRejected(ErrorCode.PASSWORD_MISMATCH, commentId, "고침", null, me);
        assertRejected(ErrorCode.GUEST_LINK_NOT_ALLOWED, commentId, "www.example.com", "1234", null);
        assertRejected(ErrorCode.GUEST_LINK_NOT_ALLOWED, commentId, "https://example.com", "1234", me); // 로그인해도 비회원 댓글이다

        edit(commentId, "고침", "1234", me);

        Comments edited = comment(commentId);
        assertThat(edited.getContent()).isEqualTo("고침");
        assertThat(edited.getGuestNickname()).isEqualTo("손님");
        assertThat(edited.getMember()).isNull();
        edit(mine(null), "회원은 https://example.com 을 넣는다", null, me);
    }

    @Test
    void 비회원_댓글은_확인과_수정과_삭제를_섞어_10번_틀리면_모두_막힌다() {
        Long commentId = guests();
        Map<String, Integer> failures = new HashMap<>();
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any()))
                .willAnswer(call -> failures.merge(call.getArgument(0), 1, Integer::sum) <= call.<Integer>getArgument(1));
        given(rateLimiter.isBlocked(anyString(), anyInt()))
                .willAnswer(call -> failures.getOrDefault(call.<String>getArgument(0), 0) >= call.<Integer>getArgument(1));

        for (int i = 0; i < 4; i++) {
            assertRejected(ErrorCode.PASSWORD_MISMATCH, commentId, "고침", "9999", null);
            assertThat(commentService.checkPassword(commentId, "9999", null)).isFalse();
        }
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, "9999"), null)).extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        }

        assertRejected(ErrorCode.TOO_MANY_REQUESTS, commentId, "고침", "1234", null);
        assertThatThrownBy(() -> commentService.checkPassword(commentId, "1234", null)).extracting("errorCode").isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 지운_댓글과_지운_글의_댓글과_없는_댓글은_404이고_지운_것은_고친_것이_아니다() {
        Long deleted = mine(null);
        Long kept = mine(null);
        Long guest = guests();
        commentService.deleteCommentByAdmin(deleted);
        assertRejected(ErrorCode.COMMENT_NOT_FOUND, deleted, "고침", null, me);

        boardService.deleteBoardByAdmin(boardId);
        assertRejected(ErrorCode.COMMENT_NOT_FOUND, kept, "고침", null, me);
        assertRejected(ErrorCode.COMMENT_NOT_FOUND, guest, "고침", "1234", null);
        assertThatThrownBy(() -> edit(0L, "고침", null, me)).extracting("errorCode").isEqualTo(ErrorCode.COMMENT_NOT_FOUND);
    }

    @Test
    void IP를_비우거나_작성자가_탈퇴해도_고친_것이_아니다() {
        Long guest = guests();
        Long member = mine(null);

        tx.executeWithoutResult(status -> {
            commentRepository.clearGuestIpBefore(LocalDateTime.now().plusDays(1));
            commentRepository.clearMember(memberRepository.findByMemberId(me).getMemberCode());
        });

        assertThat(comment(guest).getGuestIp()).isNull();
        assertThat(comment(member).getMember()).isNull();
        assertUntouched(guest);
        assertUntouched(member);
    }

    @Test
    void 지우는_중이면_고치기는_기다렸다가_404이고_내용이_바뀌지_않는다() {
        Long commentId = mine(null);
        AtomicReference<CompletableFuture<Void>> edit = new AtomicReference<>();

        tx.executeWithoutResult(status -> {
            commentService.deleteCommentByAdmin(commentId); // 지웠고 아직 커밋 전
            edit.set(CompletableFuture.runAsync(() -> edit(commentId, "고침", null, me)));
            sleep(500); // 고치기가 지우기 전의 댓글을 읽고 댓글 행을 기다리게 한다
        });

        assertThatThrownBy(() -> edit.get().get(10, TimeUnit.SECONDS)).cause().extracting("errorCode").isEqualTo(ErrorCode.COMMENT_NOT_FOUND);
        assertThat(comment(commentId).getDeletedAt()).isNotNull();
        assertUntouched(commentId);
    }

    @Test
    void 고치는_중이면_지우기는_기다렸다가_지운다() throws Exception {
        Long commentId = mine(null);
        AtomicReference<CompletableFuture<Void>> delete = new AtomicReference<>();

        tx.executeWithoutResult(status -> {
            edit(commentId, "고침", null, me);
            delete.set(CompletableFuture.runAsync(() -> commentService.deleteCommentByAdmin(commentId)));
            sleep(500); // 지우기가 글 행을 잠그고 댓글 행을 기다리게 한다
            assertThat(delete.get()).isNotDone();
        });
        delete.get().get(10, TimeUnit.SECONDS);

        assertThat(comment(commentId).getDeletedAt()).isNotNull();
        assertThat(boardRepository.findById(boardId).orElseThrow().getCommentCount()).isZero();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // --- 고칠 때도 계정 비밀번호 확인 (#364) ---

    private void editMine(Long commentId, String accountPassword) {
        commentService.editComment(commentId, new CommentEditRequestDto("고침", null, accountPassword), me);
    }

    private void editMyPost(String accountPassword) {
        boardService.updateBoard(boardId, BoardRequestDto.builder().boardTitle("고친 제목").content("내용").category(BoardCategory.FREE).accountPassword(accountPassword).build(), me);
    }

    @Test
    void 켜_두면_글_댓글_답글을_고칠_때_계정_비밀번호가_맞아야_한다() {
        jdbc.update("UPDATE member SET confirm_writes = TRUE WHERE member_id = ?", me);
        given(passwordEncoder.matches("my-pw1", "hash")).willReturn(true);
        Long comment = mine(null);
        Long reply = mine(comment);

        for (String wrong : new String[]{null, "", "wrong"}) {
            assertThatThrownBy(() -> editMyPost(wrong)).extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_MISMATCH);
            for (Long id : new Long[]{comment, reply}) {
                assertThatThrownBy(() -> editMine(id, wrong)).extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_MISMATCH);
                assertUntouched(id);
            }
        }
        assertThat(boardRepository.findById(boardId).orElseThrow().getBoardTitle()).isEqualTo("제목");
        // 보내지 않은 것은 틀린 횟수에 세지 않는다: 글, 댓글, 답글에 "wrong"을 한 번씩만
        verify(rateLimiter, times(3)).tryAcquire(startsWith("PW_CONFIRM_FAIL:"), anyInt(), any());

        editMyPost("my-pw1");
        editMine(comment, "my-pw1");
        editMine(reply, "my-pw1");

        assertThat(boardRepository.findById(boardId).orElseThrow().getBoardTitle()).isEqualTo("고친 제목");
        assertThat(comment(comment).getContent()).isEqualTo("고침");
        assertThat(comment(reply).getContent()).isEqualTo("고침");
    }

    @Test
    void 켜지_않았으면_묻지_않고_남의_글은_비밀번호를_보내도_고칠_수_없다() {
        Long comment = mine(null);

        editMyPost(null);
        editMine(comment, null);

        assertThat(comment(comment).getContent()).isEqualTo("고침");
        verify(passwordEncoder, never()).matches(any(), any());

        String other = newMember();
        jdbc.update("UPDATE member SET confirm_writes = TRUE WHERE member_id = ?", me);
        assertThatThrownBy(() -> commentService.editComment(comment, new CommentEditRequestDto("남이 고침", null, "1234"), other))
                .extracting("errorCode").isEqualTo(ErrorCode.NOT_AUTHOR);
    }
}
