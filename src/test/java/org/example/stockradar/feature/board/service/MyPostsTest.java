package org.example.stockradar.feature.board.service;

import jakarta.persistence.EntityManagerFactory;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.dto.MyBoardDto;
import org.example.stockradar.feature.board.dto.MyCommentDto;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.example.stockradar.feature.board.image.BoardImageLinker;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

/** 내가 쓴 글과 댓글 목록을 실제 MySQL에서 확인한다 (#263, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.properties.hibernate.generate_statistics=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BoardService.class, BoardAdminService.class, BoardLikeService.class, BoardImageLinker.class, ReportCloser.class, CommentService.class, BoardWriteGuard.class})
class MyPostsTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean RedisRateLimiter rateLimiter;

    @Autowired BoardService boardService;
    @Autowired BoardAdminService boardAdminService;
    @Autowired BoardLikeService boardLikeService;
    @Autowired CommentService commentService;
    @Autowired MemberRepository memberRepository;
    @Autowired EntityManagerFactory emf;

    private String me;
    private String other;

    @BeforeEach
    void setUp() {
        given(rateLimiter.tryAcquire(anyString(), anyInt(), any(Duration.class))).willReturn(true);
        given(passwordEncoder.encode(any())).willReturn("hash");
        me = newMember();
        other = newMember();
    }

    private String newMember() {
        String memberId = UUID.randomUUID() + "@test.com";
        memberRepository.save(new Member(memberId, "pw", memberId.substring(0, 12), null, Role.MEMBER));
        return memberId;
    }

    private Long board(String memberId, String title) {
        return boardService.saveBoard(BoardRequestDto.builder().boardTitle(title).content("내용").category(BoardCategory.QUESTION).build(), memberId).getBoardId();
    }

    private Long comment(String memberId, Long boardId, Long parentId, String content) {
        return commentService.insertComment(boardId, CommentRequestDto.builder().parentId(parentId).content(content).build(), memberId);
    }

    private Page<MyBoardDto> boards(int page) {
        return boardService.findMyBoards(me, PageRequest.of(page, 10));
    }

    private Page<MyCommentDto> comments(int page) {
        return commentService.findMyComments(me, PageRequest.of(page, 10));
    }

    @Test
    void 내_글만_최신순으로_주고_남의_글과_비회원_글과_지운_글은_뺀다() {
        Long first = board(me, "첫 글");
        Long second = board(me, "둘째 글");
        Long deleted = board(me, "지운 글");
        board(other, "남의 글");
        BoardRequestDto guest = BoardRequestDto.builder().boardTitle("비회원 글").content("내용")
                .category(BoardCategory.FREE).guestNickname("손님").guestPassword("1234").build();
        boardService.saveGuestBoard(guest, "1.2.3.4");
        boardAdminService.deleteBoardByAdmin(deleted);
        comment(other, first, null, "댓글");
        boardLikeService.like(first, other);

        assertThat(boards(0).getContent()).extracting(MyBoardDto::boardId).containsExactly(second, first);
        assertThat(boards(0).getContent().get(1)).satisfies(b -> {
            assertThat(b.boardTitle()).isEqualTo("첫 글");
            assertThat(b.category()).isEqualTo(BoardCategory.QUESTION);
            assertThat(b.createdAt()).isNotNull();
            assertThat(b.likeCount()).isOne();
            assertThat(b.commentCount()).isOne();
        });
    }

    @Test
    void 내_댓글과_답글만_최신순으로_주고_남의_것과_지운_것과_지운_글의_것은_뺀다() {
        Long theirs = board(other, "남의 글");
        Long gone = board(other, "지울 글");
        Long parent = comment(other, theirs, null, "남의 댓글");
        Long mine = comment(me, theirs, null, "내 댓글");
        Long reply = comment(me, theirs, parent, "내 답글");
        Long deleted = comment(me, theirs, null, "지운 댓글");
        comment(me, gone, null, "지운 글의 댓글");
        commentService.deleteCommentByAdmin(deleted);
        boardAdminService.deleteBoardByAdmin(gone);

        assertThat(comments(0).getContent()).extracting(MyCommentDto::commentId).containsExactly(reply, mine);
        assertThat(comments(0).getTotalElements()).isEqualTo(2);
        assertThat(comments(0).getContent().get(0)).satisfies(c -> {
            assertThat(c.content()).isEqualTo("내 답글");
            assertThat(c.boardId()).isEqualTo(theirs);
            assertThat(c.boardTitle()).isEqualTo("남의 글");
            assertThat(c.createdAt()).isNotNull();
        });

        // 답글을 단 댓글이 지워져도 답글은 글에 남아 있으므로 여기에도 남는다
        commentService.deleteCommentByAdmin(parent);
        assertThat(comments(0).getContent()).extracting(MyCommentDto::commentId).containsExactly(reply, mine);
    }

    @Test
    void 열_개씩_나누고_글과_댓글이_늘어도_쿼리_수가_같다() {
        Statistics statistics = emf.unwrap(SessionFactory.class).getStatistics();
        List<Long> boardIds = new ArrayList<>();
        // 개수를 세는 쿼리도 나가게 11개로 맞춘다
        for (int i = 0; i < 11; i++) {
            boardIds.add(board(me, "글 " + i));
            comment(me, boardIds.get(0), null, "댓글 " + i);
        }
        statistics.clear();
        assertThat(boards(0).getContent()).hasSize(10);
        assertThat(comments(0).getContent()).hasSize(10);
        long before = statistics.getPrepareStatementCount();
        assertThat(boards(1).getContent()).extracting(MyBoardDto::boardId).containsExactly(boardIds.get(0));
        assertThat(comments(1).getContent()).hasSize(1);

        boardIds.forEach(id -> comment(me, id, null, "글마다 다른 댓글"));
        statistics.clear();
        boards(0);
        assertThat(comments(0).getContent()).extracting(MyCommentDto::boardId).doesNotHaveDuplicates();
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(before);
    }
}
