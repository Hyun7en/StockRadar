package org.example.stockradar.feature.board.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.image.BoardImageLinker;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 게시글 조회수 (#101). 실제 MySQL에서 서비스 트랜잭션이 커밋되도록 테스트 트랜잭션을 끈다.
 * 클래스 안의 테스트는 각자 회원·게시글을 새로 만들어 서로 영향을 주지 않는다.
 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BoardService.class, BoardImageLinker.class, ReportCloser.class, BoardWriteGuard.class})
class BoardViewCountTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean RedisRateLimiter rateLimiter; // 비회원 제한·비밀번호 실패 횟수 (BoardWriteGuard)

    @Autowired BoardService boardService;
    @Autowired BoardRepository boardRepository;
    @Autowired MemberRepository memberRepository;

    private Long newBoard() {
        String memberId = UUID.randomUUID() + "@test.com";
        memberRepository.save(new Member(memberId, "pw", memberId.substring(0, 12), null, Role.MEMBER));
        return boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
    }

    private long viewCountInDb(Long boardId) {
        return boardRepository.findById(boardId).orElseThrow().getViewCount();
    }

    @Test
    void 상세_응답에_이번_조회가_반영된다() {
        Long boardId = newBoard();

        BoardResponseDto first = boardService.findBoardResponseDtoByBoardId(boardId);
        BoardResponseDto second = boardService.findBoardResponseDtoByBoardId(boardId);

        assertThat(first.getViewCount()).isEqualTo(1L);
        assertThat(second.getViewCount()).isEqualTo(2L);
        assertThat(viewCountInDb(boardId)).isEqualTo(2L);
    }

    @Test
    void 조회만_하면_수정_시각이_생기지_않는다() {
        Long boardId = newBoard();

        BoardResponseDto viewed = boardService.findBoardResponseDtoByBoardId(boardId);

        assertThat(viewed.getUpdatedAt()).isNull();
        assertThat(boardRepository.findById(boardId).orElseThrow().getUpdatedAt()).isNull();
    }

    @Test
    void 동시에_조회해도_요청_수만큼_오른다() throws Exception {
        Long boardId = newBoard();
        int requests = 20;

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<BoardResponseDto>> views = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                views.add(() -> boardService.findBoardResponseDtoByBoardId(boardId));
            }
            for (Future<BoardResponseDto> f : pool.invokeAll(views)) {
                f.get(); // 예외가 있으면 여기서 실패
            }
        } finally {
            pool.shutdown();
        }

        assertThat(viewCountInDb(boardId)).isEqualTo(requests);
    }
}
