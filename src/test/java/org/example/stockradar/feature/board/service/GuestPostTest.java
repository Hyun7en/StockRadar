package org.example.stockradar.feature.board.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.dto.CommentDeleteRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.dto.CommentResponseDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.example.stockradar.feature.board.entity.Comments;
import org.example.stockradar.feature.board.image.BoardImageLinker;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.example.stockradar.feature.board.scheduler.GuestIpCleanupScheduler;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 비회원 글·댓글 (#215). 실제 MySQL에서 V9 스키마와 서비스 트랜잭션을 확인한다.
 * 입력 규칙과 횟수 제한은 BoardWriteGuardTest에서 보고, 여기서는 제한을 늘 통과시킨다.
 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BoardService.class, BoardImageLinker.class, ReportCloser.class, CommentService.class, BoardWriteGuard.class, GuestIpCleanupScheduler.class, GuestPostTest.Encoder.class})
class GuestPostTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TestConfiguration
    static class Encoder {
        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }
    }

    @MockitoBean RedisRateLimiter rateLimiter;

    @Autowired BoardService boardService;
    @Autowired CommentService commentService;
    @Autowired GuestIpCleanupScheduler cleanup;
    @Autowired BoardRepository boardRepository;
    @Autowired CommentRepository commentRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any())).willReturn(true);
    }

    private static ErrorCode code(Throwable e) {
        return ((BusinessException) e).getErrorCode();
    }

    private String newMember(String password) {
        String memberId = UUID.randomUUID() + "@test.com";
        String hash = password == null ? "" : passwordEncoder.encode(password); // 소셜로만 가입한 회원은 빈 비밀번호
        memberRepository.save(new Member(memberId, hash, "m" + memberId.substring(0, 8), null, Role.MEMBER));
        return memberId;
    }

    private static BoardRequestDto guestPost(String title, String content, String password) {
        BoardRequestDto dto = new BoardRequestDto(title, content);
        dto.setGuestNickname("손님");
        dto.setGuestPassword(password);
        return dto;
    }

    private Long newGuestBoard() {
        return boardService.saveGuestBoard(guestPost("제목", "내용", "1234"), "1.2.3.4").getBoardId();
    }

    private Long newGuestComment(Long boardId) {
        return commentService.insertGuestComment(CommentRequestDto.builder().boardId(boardId).content("댓글")
                .guestNickname("손님").guestPassword("1234").build(), "5.6.7.8");
    }

    private Board board(Long boardId) {
        return boardRepository.findById(boardId).orElseThrow();
    }

    private Comments comment(Long commentId) {
        return commentRepository.findById(commentId).orElseThrow();
    }

    @Test
    void 비회원_글은_비회원_표시와_닉네임으로_보이고_공개_응답에_IP와_비밀번호가_없다() {
        Long boardId = newGuestBoard();

        Board saved = board(boardId);
        assertThat(saved.getMember()).isNull();
        assertThat(saved.getGuestIp()).isEqualTo("1.2.3.4");
        assertThat(saved.getGuestPassword()).isNotEqualTo("1234");
        assertThat(passwordEncoder.matches("1234", saved.getGuestPassword())).isTrue();

        BoardResponseDto detail = boardService.findBoard(boardId).markMine(null);
        assertThat(detail.isGuest()).isTrue();
        assertThat(detail.getNickname()).isEqualTo("손님");
        assertThat(detail.isMine()).isFalse();
        assertThat(boardService.findBoards(null, null, null, PageRequest.of(0, 50)).getContent())
                .filteredOn(b -> b.getBoardId().equals(boardId)).singleElement()
                .satisfies(b -> assertThat(b.isGuest()).isTrue());

        String json = JsonMapper.builder().build().writeValueAsString(detail);
        assertThat(json).contains("\"guest\":true")
                .doesNotContain("1.2.3.4").doesNotContain(saved.getGuestPassword()).doesNotContain("guestPassword").doesNotContain("guestIp");
    }

    @Test
    void 회원_글과_탈퇴한_회원_글은_비회원_표시가_없다() {
        String memberId = newMember("pw");
        Long boardId = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();

        BoardResponseDto detail = boardService.findBoard(boardId);
        assertThat(detail.isGuest()).isFalse();
        assertThat(board(boardId).getGuestIp()).isNull();
    }

    @Test
    void 로그인한_회원이_비회원_정보를_보내도_회원_글로_저장한다() {
        String memberId = newMember("pw");

        Long boardId = boardService.saveBoard(guestPost("제목", "내용", "1234"), memberId).getBoardId();

        assertThat(boardService.findBoard(boardId).markMine(memberId).isMine()).isTrue();
        assertThat(board(boardId).getGuestNickname()).isNull();
        assertThat(board(boardId).getGuestPassword()).isNull();
    }

    @Test
    void 비회원_글은_글_비밀번호로만_고친다() {
        Long boardId = newGuestBoard();
        String member = newMember("pw");

        BoardRequestDto noPassword = new BoardRequestDto("바꾼 제목", "바꾼 내용");
        assertThatThrownBy(() -> boardService.updateBoard(boardId, noPassword, null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        // 로그인한 회원도 비밀번호 없이는 못 고친다
        assertThatThrownBy(() -> boardService.updateBoard(boardId, noPassword, member))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThatThrownBy(() -> boardService.updateBoard(boardId, guestPost("바꾼 제목", "바꾼 내용", "9999"), null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThat(board(boardId).getBoardTitle()).isEqualTo("제목");

        boardService.updateBoard(boardId, guestPost("바꾼 제목", "바꾼 내용", "1234"), null);

        assertThat(board(boardId).getBoardTitle()).isEqualTo("바꾼 제목");
        assertThat(board(boardId).getGuestNickname()).isEqualTo("손님");
        assertThat(board(boardId).getUpdatedAt()).isNotNull();
    }

    @Test
    void 비회원_글을_고칠_때도_링크를_넣을_수_없다() {
        Long boardId = newGuestBoard();

        assertThatThrownBy(() -> boardService.updateBoard(boardId, guestPost("제목", "https://a.com", "1234"), null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.GUEST_LINK_NOT_ALLOWED);
        assertThat(board(boardId).getUpdatedAt()).isNull();
    }

    @Test
    void 비회원도_말머리와_모델을_고르고_고칠_때_모델_연결을_풀_수_있다() {
        BoardRequestDto post = guestPost("제목", "내용", "1234");
        post.setCategory(BoardCategory.RESTOCK);
        post.setModel("RTX5070"); // 저장은 정해진 slug로 한다
        Long boardId = boardService.saveGuestBoard(post, "1.2.3.4").getBoardId();

        assertThat(boardService.findBoard(boardId).getCategory()).isEqualTo(BoardCategory.RESTOCK);
        assertThat(boardService.findBoard(boardId).getModel()).isEqualTo("rtx5070");

        post.setCategory(BoardCategory.QUESTION);
        post.setModel(null);
        boardService.updateBoard(boardId, post, null);

        assertThat(boardService.findBoard(boardId).getCategory()).isEqualTo(BoardCategory.QUESTION);
        assertThat(boardService.findBoard(boardId).getModel()).isNull();
    }

    @Test
    void 추적하지_않는_모델은_쓸_때와_고칠_때_거절하고_횟수_제한을_쓰지_않는다() {
        String memberId = newMember("pw");
        Long boardId = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
        BoardRequestDto post = guestPost("제목", "내용", "1234");
        post.setModel("rtx4070");

        assertThatThrownBy(() -> boardService.saveGuestBoard(post, "1.2.3.4"))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.INVALID_INPUT);
        verify(rateLimiter, never()).tryAcquire(anyString(), anyInt(), any());
        assertThatThrownBy(() -> boardService.saveBoard(post, memberId))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> boardService.updateBoard(boardId, post, memberId))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    void 추적하지_않는_모델로_목록을_찾으면_제품_목록과_같은_404() {
        assertThatThrownBy(() -> boardService.findBoards(null, "rtx4070", null, PageRequest.of(0, 10)))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.PRODUCT_NOT_FOUND);
    }

    @Test
    void 회원은_링크를_넣을_수_있다() {
        String memberId = newMember("pw");
        Long boardId = boardService.saveBoard(new BoardRequestDto("제목", "https://a.com"), memberId).getBoardId();

        boardService.updateBoard(boardId, new BoardRequestDto("www.a.com", "http://b.com"), memberId);

        assertThat(board(boardId).getBoardTitle()).isEqualTo("www.a.com");
    }

    @Test
    void 비회원_글은_글_비밀번호로만_지운다() {
        Long boardId = newGuestBoard();
        // 비밀번호가 없는 소셜 회원은 비밀번호 없이 자기 글을 지운다(#168). 그 길로 비회원 글이 지워지면 안 된다
        String social = newMember(null);

        assertThatThrownBy(() -> boardService.deleteBoard(boardId, null, null)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThatThrownBy(() -> boardService.deleteBoard(boardId, "", null)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThatThrownBy(() -> boardService.deleteBoard(boardId, null, social)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThatThrownBy(() -> boardService.deleteBoard(boardId, "9999", null)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThat(board(boardId).getDeletedAt()).isNull();

        boardService.deleteBoard(boardId, "1234", null);
        assertThat(board(boardId).getDeletedAt()).isNotNull();
    }

    @Test
    void 비로그인으로는_회원_글을_고치거나_지울_수_없다() {
        String memberId = newMember("pw");
        Long boardId = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();

        // 회원 글에 비회원 비밀번호나 회원 비밀번호를 보내도 로그인해야 한다
        assertThatThrownBy(() -> boardService.updateBoard(boardId, guestPost("제목", "내용", "1234"), null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.UNAUTHORIZED);
        assertThatThrownBy(() -> boardService.deleteBoard(boardId, "pw", null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.UNAUTHORIZED);
        assertThat(board(boardId).getDeletedAt()).isNull();
    }

    @Test
    void 비회원_댓글은_비회원_표시로_보이고_댓글_비밀번호로만_지운다() {
        String memberId = newMember("pw");
        Long boardId = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
        Long commentId = newGuestComment(boardId);

        assertThat(comment(commentId).getGuestIp()).isEqualTo("5.6.7.8");
        assertThat(board(boardId).getCommentCount()).isEqualTo(1L);
        CommentResponseDto shown = commentService.getComments(boardId, PageRequest.of(0, 10), null).getContent().get(0);
        assertThat(shown.isGuest()).isTrue();
        assertThat(shown.getNickname()).isEqualTo("손님");
        assertThat(shown.isMine()).isFalse();

        // 글쓴 회원도, 비밀번호가 없는 소셜 회원도 댓글 비밀번호 없이는 못 지운다
        String social = newMember(null);
        assertThatThrownBy(() -> commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, null), social)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThatThrownBy(() -> commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, ""), null)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThatThrownBy(() -> commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, "pw"), memberId)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThat(board(boardId).getCommentCount()).isEqualTo(1L);

        commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, "1234"), null);
        assertThat(comment(commentId).getDeletedAt()).isNotNull();
        assertThat(board(boardId).getCommentCount()).isZero();
    }

    @Test
    void 비로그인으로는_회원_댓글을_지울_수_없다() {
        String memberId = newMember("pw");
        Long boardId = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
        Long commentId = commentService.insertComment(CommentRequestDto.builder().boardId(boardId).content("회원 댓글").build(), memberId);

        assertThatThrownBy(() -> commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, "pw"), null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.UNAUTHORIZED);
        assertThat(comment(commentId).getDeletedAt()).isNull();
    }

    /** 실제 제한과 같이 센다: 10번 틀리면 막히고, 맞으면 처음부터 */
    private void countFailures() {
        Map<String, Integer> failures = new HashMap<>();
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any()))
                .willAnswer(call -> failures.merge(call.getArgument(0), 1, Integer::sum) <= call.<Integer>getArgument(1));
        given(rateLimiter.isBlocked(anyString(), anyInt()))
                .willAnswer(call -> failures.getOrDefault(call.<String>getArgument(0), 0) >= call.<Integer>getArgument(1));
        willAnswer(call -> failures.remove(call.<String>getArgument(0))).given(rateLimiter).reset(anyString());
    }

    @Test
    void 비밀번호_확인은_지우거나_고치지_않고_맞는지만_본다() {
        Long boardId = newGuestBoard();
        Long commentId = newGuestComment(boardId);
        String social = newMember(null); // 비밀번호 없이 자기 글을 지우는 길(#168)로 비회원 글을 확인할 수 없다

        assertThat(boardService.checkPassword(boardId, "9999", null)).isFalse();
        assertThat(boardService.checkPassword(boardId, null, social)).isFalse();
        assertThat(boardService.checkPassword(boardId, "1234", null)).isTrue();
        assertThat(commentService.checkPassword(commentId, "9999", null)).isFalse();
        assertThat(commentService.checkPassword(commentId, "", social)).isFalse();
        assertThat(commentService.checkPassword(commentId, "1234", null)).isTrue();

        assertThat(board(boardId).getDeletedAt()).isNull();
        assertThat(comment(commentId).getDeletedAt()).isNull();
        assertThat(board(boardId).getCommentCount()).isEqualTo(1L);
    }

    @Test
    void 비회원_글은_확인과_수정과_삭제를_섞어_10번_틀리면_모두_막힌다() {
        Long boardId = newGuestBoard();
        countFailures();

        for (int i = 0; i < 4; i++) {
            assertThat(boardService.checkPassword(boardId, "9999", null)).isFalse();
            assertThatThrownBy(() -> boardService.deleteBoard(boardId, "9999", null)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        }
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> boardService.updateBoard(boardId, guestPost("제목", "내용", "9999"), null))
                    .extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        }

        // 이제 맞는 비밀번호도 받지 않는다
        assertThatThrownBy(() -> boardService.checkPassword(boardId, "1234", null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        assertThatThrownBy(() -> boardService.updateBoard(boardId, guestPost("제목", "내용", "1234"), null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        assertThatThrownBy(() -> boardService.deleteBoard(boardId, "1234", null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 비회원_댓글은_확인과_삭제를_섞어_10번_틀리면_둘_다_막힌다() {
        Long commentId = newGuestComment(newGuestBoard());
        countFailures();

        for (int i = 0; i < 5; i++) {
            assertThat(commentService.checkPassword(commentId, "9999", null)).isFalse();
            assertThatThrownBy(() -> commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, "9999"), null)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        }

        assertThatThrownBy(() -> commentService.checkPassword(commentId, "1234", null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        assertThatThrownBy(() -> commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, "1234"), null))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 회원_글과_댓글의_확인은_계정_비밀번호로_하고_글과_댓글의_틀린_횟수를_함께_센다() {
        String memberId = newMember("pw");
        Long boardId = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
        Long commentId = commentService.insertComment(CommentRequestDto.builder().boardId(boardId).content("댓글").build(), memberId);
        countFailures();

        assertThat(boardService.checkPassword(boardId, "pw", memberId)).isTrue();
        assertThat(commentService.checkPassword(commentId, "pw", memberId)).isTrue();
        for (int i = 0; i < 5; i++) {
            assertThat(i % 2 == 0 ? boardService.checkPassword(boardId, "wrong", memberId)
                    : commentService.checkPassword(commentId, "wrong", memberId)).isFalse();
        }
        assertThatThrownBy(() -> commentService.checkPassword(commentId, "pw", memberId))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        assertThatThrownBy(() -> boardService.deleteBoard(boardId, "pw", memberId))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 남의_회원_글과_댓글은_확인할_수_없고_지웠거나_없으면_404() {
        String owner = newMember("pw");
        String other = newMember("pw");
        Long boardId = boardService.saveBoard(new BoardRequestDto("제목", "내용"), owner).getBoardId();
        Long commentId = commentService.insertComment(CommentRequestDto.builder().boardId(boardId).content("댓글").build(), owner);

        // 주인의 비밀번호를 알아도 맞는지 알려 주지 않고, 주인의 틀린 횟수도 쓰지 않는다
        assertThatThrownBy(() -> boardService.checkPassword(boardId, "pw", other)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.NOT_AUTHOR);
        assertThatThrownBy(() -> commentService.checkPassword(commentId, "pw", other)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.NOT_AUTHOR);
        assertThatThrownBy(() -> boardService.checkPassword(boardId, "pw", null)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.UNAUTHORIZED);
        assertThatThrownBy(() -> commentService.checkPassword(commentId, "pw", null)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.UNAUTHORIZED);
        verifyNoInteractions(rateLimiter);

        commentService.deleteCommentByAdmin(commentId);
        boardService.deleteBoardByAdmin(boardId);
        assertThatThrownBy(() -> commentService.checkPassword(commentId, "pw", owner)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.COMMENT_NOT_FOUND);
        assertThatThrownBy(() -> boardService.checkPassword(boardId, "pw", owner)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);
    }

    @Test
    void 지운_글의_댓글은_비회원도_달_수_없다() {
        Long boardId = newGuestBoard();
        boardService.deleteBoardByAdmin(boardId);

        assertThatThrownBy(() -> newGuestComment(boardId))
                .extracting(GuestPostTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);
    }

    @Test
    void IP_형식이_아니면_글과_댓글을_저장하지_않고_400() {
        // 백엔드에 직접 요청하며 X-Real-IP를 꾸미면 그 값이 접속 IP로 온다 (docs/deploy.md)
        String notIp = "a".repeat(46);
        long boards = boardRepository.count();
        Long boardId = newGuestBoard();

        assertThatThrownBy(() -> boardService.saveGuestBoard(guestPost("제목", "내용", "1234"), notIp))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        assertThatThrownBy(() -> commentService.insertGuestComment(CommentRequestDto.builder().boardId(boardId).content("댓글")
                .guestNickname("손님").guestPassword("1234").build(), notIp))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));

        assertThat(boardRepository.count()).isEqualTo(boards + 1);
        assertThat(board(boardId).getCommentCount()).isZero();
    }

    @Test
    void 관리자는_지운_글과_댓글의_작성_IP도_본다() {
        String memberId = newMember("pw");
        Long memberBoard = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
        Long guestBoard = newGuestBoard();
        Long guestComment = newGuestComment(memberBoard);
        boardService.deleteBoardByAdmin(guestBoard);
        commentService.deleteCommentByAdmin(guestComment);

        assertThat(boardService.findGuestIp(guestBoard)).isEqualTo("1.2.3.4");
        assertThat(commentService.findGuestIp(guestComment)).isEqualTo("5.6.7.8");
        assertThat(boardService.findGuestIp(memberBoard)).isNull();
        assertThatThrownBy(() -> boardService.findGuestIp(-1L)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        assertThatThrownBy(() -> commentService.findGuestIp(-1L)).extracting(GuestPostTest::code).isEqualTo(ErrorCode.COMMENT_NOT_FOUND);
    }

    @Test
    void 석_달이_지난_IP만_지우고_지운_글에도_적용하며_수정_시각은_그대로다() {
        String memberId = newMember("pw");
        Long hostBoard = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
        Long oldBoard = newGuestBoard();
        Long oldDeletedBoard = newGuestBoard();
        Long newBoard = newGuestBoard();
        Long oldComment = newGuestComment(hostBoard);
        Long oldDeletedComment = newGuestComment(hostBoard);
        Long newComment = newGuestComment(hostBoard);
        boardService.deleteBoardByAdmin(oldDeletedBoard);
        commentService.deleteCommentByAdmin(oldDeletedComment);
        LocalDateTime old = LocalDateTime.now().minusMonths(3).minusDays(1);
        jdbc.update("UPDATE board SET created_at = ? WHERE board_id IN (?, ?)", old, oldBoard, oldDeletedBoard);
        jdbc.update("UPDATE comments SET created_at = ? WHERE comment_id IN (?, ?)", old, oldComment, oldDeletedComment);
        LocalDateTime deletedCommentUpdatedAt = comment(oldDeletedComment).getUpdatedAt();

        cleanup.clearOldGuestIps();

        assertThat(board(oldBoard).getGuestIp()).isNull();
        assertThat(board(oldDeletedBoard).getGuestIp()).isNull();
        assertThat(board(newBoard).getGuestIp()).isEqualTo("1.2.3.4");
        assertThat(comment(oldComment).getGuestIp()).isNull();
        assertThat(comment(oldDeletedComment).getGuestIp()).isNull();
        assertThat(comment(newComment).getGuestIp()).isEqualTo("5.6.7.8");
        // IP만 지우므로 "수정" 표시가 생기거나 바뀌지 않고, 닉네임과 비밀번호는 남는다
        assertThat(board(oldBoard).getUpdatedAt()).isNull();
        assertThat(comment(oldComment).getUpdatedAt()).isNull();
        assertThat(comment(oldDeletedComment).getUpdatedAt()).isEqualTo(deletedCommentUpdatedAt);
        assertThat(board(oldBoard).getGuestNickname()).isEqualTo("손님");
        assertThat(board(oldBoard).getGuestPassword()).isNotNull();
    }

    @Test
    void 지운_지_석_달이_지난_글만_본문과_댓글까지_완전히_지운다() {
        String memberId = newMember("pw");
        Long oldBoard = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
        Long recentBoard = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
        newGuestComment(oldBoard);
        newGuestComment(recentBoard);
        boardService.deleteBoardByAdmin(oldBoard);
        boardService.deleteBoardByAdmin(recentBoard);
        jdbc.update("UPDATE board SET deleted_at = ? WHERE board_id = ?", LocalDateTime.now().minusMonths(3).minusDays(1), oldBoard);

        boardService.deleteOldSoftDeletedBoards();

        for (String table : List.of("board", "board_content", "comments")) {
            assertThat(rows(table, oldBoard)).as(table).isZero();
            assertThat(rows(table, recentBoard)).as(table).isEqualTo(1);
        }
    }

    private Integer rows(String table, Long boardId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE board_id = ?", Integer.class, boardId);
    }
}
