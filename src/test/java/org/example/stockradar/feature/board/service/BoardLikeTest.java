package org.example.stockradar.feature.board.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardLikeDto;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.image.BoardImageLinker;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 글 추천 (#257). 동시 요청과 외래 키까지 보도록 실제 MySQL에서 커밋한다. 테스트마다 회원과 글을 새로 만든다 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BoardService.class, BoardAdminService.class, BoardLikeService.class, BoardImageLinker.class, ReportCloser.class, BoardWriteGuard.class})
class BoardLikeTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean RedisRateLimiter rateLimiter;

    @Autowired BoardService boardService;
    @Autowired BoardAdminService boardAdminService;
    @Autowired BoardLikeService boardLikeService;
    @Autowired BoardRepository boardRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired JdbcTemplate jdbc;

    private final String author = UUID.randomUUID() + "@test.com";

    private String newMember() {
        return newMember(UUID.randomUUID() + "@test.com");
    }

    private String newMember(String memberId) {
        memberRepository.save(new Member(memberId, "pw", memberId.substring(0, 12), null, Role.MEMBER));
        return memberId;
    }

    private Long newBoard() {
        return boardService.saveBoard(new BoardRequestDto("제목", "내용"), newMember(author)).getBoardId();
    }

    private Board board(Long boardId) {
        return boardRepository.findById(boardId).orElseThrow();
    }

    /** 저장된 추천 수가 실제 추천한 사람 수와 같은지도 함께 본다 */
    private void assertLikes(Long boardId, int expected) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM board_like WHERE board_id = ?", Integer.class, boardId)).isEqualTo(expected);
        assertThat(board(boardId).getLikeCount()).isEqualTo(expected);
    }

    private static void runAtOnce(List<Callable<BoardLikeDto>> requests) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            for (Future<BoardLikeDto> f : pool.invokeAll(requests)) {
                f.get(); // 예외(데드락 포함)가 있으면 여기서 실패
            }
        } finally {
            pool.shutdown();
        }
    }

    @Test
    void 두_번_추천하고_두_번_취소해도_한_번_한_것과_같다() {
        Long boardId = newBoard();
        String me = newMember();

        assertThat(boardLikeService.like(boardId, me)).isEqualTo(new BoardLikeDto(1, true));
        assertThat(boardLikeService.like(boardId, me)).isEqualTo(new BoardLikeDto(1, true));
        assertThat(boardLikeService.isLiked(boardId, me)).isTrue();
        assertThat(boardLikeService.isLiked(boardId, author)).isFalse();
        assertThat(boardLikeService.isLiked(boardId, null)).isFalse();
        assertLikes(boardId, 1);

        assertThat(boardLikeService.unlike(boardId, me)).isEqualTo(new BoardLikeDto(0, false));
        assertThat(boardLikeService.unlike(boardId, me)).isEqualTo(new BoardLikeDto(0, false));
        assertThat(boardLikeService.isLiked(boardId, me)).isFalse();
        assertLikes(boardId, 0);
    }

    @Test
    void 추천은_수정_시각과_조회수를_바꾸지_않는다() {
        Long boardId = newBoard();
        String me = newMember();

        boardLikeService.like(boardId, me);
        boardLikeService.unlike(boardId, me);
        boardLikeService.like(boardId, me);

        assertThat(board(boardId).getUpdatedAt()).isNull();
        assertThat(board(boardId).getViewCount()).isZero();
        assertThat(boardService.findBoard(boardId).likeCount()).isEqualTo(1L);
    }

    @Test
    void 같은_회원이_동시에_여러_번_추천해도_하나만_센다() throws Exception {
        Long boardId = newBoard();
        String me = newMember();
        List<Callable<BoardLikeDto>> requests = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            requests.add(() -> boardLikeService.like(boardId, me));
        }

        runAtOnce(requests);

        assertLikes(boardId, 1);
    }

    @Test
    void 같은_회원의_추천과_취소가_섞여_들어와도_수와_줄_수가_같다() throws Exception {
        Long boardId = newBoard();
        String me = newMember();
        List<Callable<BoardLikeDto>> requests = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            boolean like = i % 2 == 0;
            requests.add(() -> like ? boardLikeService.like(boardId, me) : boardLikeService.unlike(boardId, me));
        }

        runAtOnce(requests);

        assertLikes(boardId, boardLikeService.isLiked(boardId, me) ? 1 : 0);
    }

    @Test
    void 여러_회원이_동시에_추천하고_취소해도_수와_줄_수가_같다() throws Exception {
        Long boardId = newBoard();
        List<Callable<BoardLikeDto>> requests = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String member = newMember();
            if (i % 4 == 0) { // 넷 중 하나는 이미 추천해 두고 취소한다
                boardLikeService.like(boardId, member);
                requests.add(() -> boardLikeService.unlike(boardId, member));
            } else {
                requests.add(() -> boardLikeService.like(boardId, member));
            }
        }

        runAtOnce(requests);

        assertLikes(boardId, 15);
    }

    @Test
    void 자기_글은_추천할_수_없다() {
        Long boardId = newBoard();

        assertThatThrownBy(() -> boardLikeService.like(boardId, author)).extracting("errorCode").isEqualTo(ErrorCode.OWN_BOARD_LIKE);
        assertLikes(boardId, 0);
    }

    @Test
    void 작성자가_없는_글도_추천한다() {
        Long boardId = newBoard();
        jdbc.update("UPDATE board SET member_code = NULL WHERE board_id = ?", boardId); // 비회원이나 탈퇴한 회원의 글

        boardLikeService.like(boardId, newMember());

        assertLikes(boardId, 1);
    }

    @Test
    void 지웠거나_없는_글은_추천도_취소도_할_수_없다() {
        Long boardId = newBoard();
        String me = newMember();
        boardLikeService.like(boardId, me);
        boardAdminService.deleteBoardByAdmin(boardId);

        for (Long id : List.of(boardId, -1L)) {
            assertThatThrownBy(() -> boardLikeService.like(id, me)).extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
            assertThatThrownBy(() -> boardLikeService.unlike(id, me)).extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        }
        assertLikes(boardId, 1);
    }

    @Test
    void 인기글은_최근_30일에_쓴_글이다() {
        Long recent = newBoard();
        Long old = boardService.saveBoard(new BoardRequestDto("오래된 글", "내용"), author).getBoardId();
        jdbc.update("UPDATE board SET like_count = 100, created_at = ? WHERE board_id = ?", LocalDateTime.now().minusDays(30).plusMinutes(1), recent);
        jdbc.update("UPDATE board SET like_count = 100, created_at = ? WHERE board_id = ?", LocalDateTime.now().minusDays(30).minusMinutes(1), old);

        assertThat(boardService.findPopular()).extracting(BoardResponseDto::boardId).contains(recent).doesNotContain(old);
    }

    @Test
    void 추천이_있는_글도_석_달_뒤_완전히_지워진다() {
        Long boardId = newBoard();
        boardLikeService.like(boardId, newMember());
        jdbc.update("UPDATE board SET deleted_at = NOW(6) - INTERVAL 4 MONTH WHERE board_id = ?", boardId);

        boardService.deleteOldSoftDeletedBoards();

        assertThat(boardRepository.findById(boardId)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM board_like WHERE board_id = ?", Integer.class, boardId)).isZero();
    }
}
