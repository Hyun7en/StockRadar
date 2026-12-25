package org.example.stockradar.feature.board.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.image.BoardImageLinker;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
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

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/**
 * 지운 게시글은 수정·재삭제할 수 없다 (#118). 실제 MySQL에서 서비스 트랜잭션이 커밋되도록 테스트 트랜잭션을 끈다.
 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BoardService.class, BoardImageLinker.class, ReportCloser.class, BoardWriteGuard.class})
class BoardDeletedTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean RedisRateLimiter rateLimiter; // 비회원 제한·비밀번호 실패 횟수 (BoardWriteGuard)

    @Autowired BoardService boardService;
    @Autowired BoardRepository boardRepository;
    @Autowired MemberRepository memberRepository;

    private String memberId;

    /** 글을 쓰고 지운 뒤 id를 돌려준다 */
    private Long deletedBoard() {
        memberId = UUID.randomUUID() + "@test.com";
        memberRepository.save(new Member(memberId, "pw", memberId.substring(0, 12), null, Role.MEMBER));
        Long boardId = boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
        given(passwordEncoder.matches(any(), any())).willReturn(true);
        boardService.deleteBoard(boardId, "pw", memberId);
        return boardId;
    }

    @Test
    void 지운_게시글은_수정할_수_없다() {
        Long boardId = deletedBoard();
        LocalDateTime updatedAt = boardRepository.findById(boardId).orElseThrow().getUpdatedAt(); // 삭제 때 찍힌 값

        assertThatThrownBy(() -> boardService.updateBoard(boardId, new BoardRequestDto("바꾼 제목", "바꾼 내용"), memberId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        Board board = boardRepository.findById(boardId).orElseThrow();
        assertThat(board.getBoardTitle()).isEqualTo("제목");
        assertThat(board.getUpdatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void 지운_게시글은_다시_지울_수_없다() {
        Long boardId = deletedBoard();
        LocalDateTime deletedAt = boardRepository.findById(boardId).orElseThrow().getDeletedAt();

        assertThatThrownBy(() -> boardService.deleteBoard(boardId, "pw", memberId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        assertThat(boardRepository.findById(boardId).orElseThrow().getDeletedAt()).isEqualTo(deletedAt);
    }
}
