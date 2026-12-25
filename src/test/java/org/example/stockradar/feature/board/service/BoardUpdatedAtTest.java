package org.example.stockradar.feature.board.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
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

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/**
 * 게시글 수정 시각은 작성자가 고쳤을 때만 찍힌다 (#125). 실제 MySQL에서 서비스 트랜잭션이 커밋되도록 테스트 트랜잭션을 끈다.
 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({BoardService.class, BoardImageLinker.class, ReportCloser.class, BoardWriteGuard.class})
class BoardUpdatedAtTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean RedisRateLimiter rateLimiter; // 비회원 제한·비밀번호 실패 횟수 (BoardWriteGuard)

    @Autowired BoardService boardService;
    @Autowired BoardRepository boardRepository;
    @Autowired MemberRepository memberRepository;

    private String memberId;

    private Long newBoard() {
        memberId = UUID.randomUUID() + "@test.com";
        memberRepository.save(new Member(memberId, "pw", memberId.substring(0, 12), null, Role.MEMBER));
        return boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
    }

    private LocalDateTime updatedAt(Long boardId) {
        return boardRepository.findById(boardId).orElseThrow().getUpdatedAt();
    }

    @Test
    void 제목을_고치면_수정_시각이_생긴다() {
        Long boardId = newBoard();

        boardService.updateBoard(boardId, new BoardRequestDto("바꾼 제목", "내용"), memberId);

        assertThat(updatedAt(boardId)).isNotNull();
    }

    @Test
    void 내용만_고쳐도_수정_시각이_생긴다() {
        Long boardId = newBoard();

        boardService.updateBoard(boardId, new BoardRequestDto("제목", "바꾼 내용"), memberId);

        assertThat(updatedAt(boardId)).isNotNull();
        assertThat(boardService.findBoard(boardId).getUpdatedAt()).isNotNull(); // 상세 화면의 "(수정 …)" 근거
    }

    @Test
    void 삭제는_수정이_아니다() {
        Long boardId = newBoard();
        given(passwordEncoder.matches(any(), any())).willReturn(true);

        boardService.deleteBoard(boardId, "pw", memberId);

        assertThat(boardRepository.findById(boardId).orElseThrow().getDeletedAt()).isNotNull();
        assertThat(updatedAt(boardId)).isNull();
    }
}
