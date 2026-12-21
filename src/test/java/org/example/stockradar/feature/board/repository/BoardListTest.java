package org.example.stockradar.feature.board.repository;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.BoardContent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

/** 개수를 따로 세는 쿼리가 목록과 같은 조건인지 실제 MySQL에서 확인한다 (#154, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class BoardListTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0");

    @Autowired TestEntityManager em;
    @Autowired BoardRepository boardRepository;

    @BeforeEach
    void setUp() {
        Member member = em.persist(new Member("a@test.com", "pw", "작성자", null, Role.MEMBER));
        for (String title : new String[]{"RTX 5060 재고", "RTX 5070 재고", "파워 질문", "지운 재고 글"}) {
            Board board = Board.builder().boardTitle(title).member(member).build();
            board.addBoardContent(BoardContent.builder().content("내용").build());
            em.persist(board);
            em.flush();
        }
        em.getEntityManager().createNativeQuery("UPDATE board SET deleted_at = NOW(6) WHERE board_title = '지운 재고 글'").executeUpdate();
        // 만든 시각이 겹치지 않게 벌려 둔다
        em.getEntityManager().createNativeQuery("UPDATE board SET created_at = TIMESTAMPADD(MINUTE, board_id, '2026-01-01')").executeUpdate();
        em.clear();
    }

    @Test
    void 목록과_개수_모두_지운_글을_빼고_최신순이다() {
        Page<BoardResponseDto> page = boardRepository.findBoardListDto(PageRequest.of(0, 2));

        assertThat(page.getContent()).extracting(BoardResponseDto::getBoardTitle).containsExactly("파워 질문", "RTX 5070 재고");
        assertThat(page.getTotalElements()).isEqualTo(3);
    }

    @Test
    void 검색_결과와_개수가_같은_조건이다() {
        Page<BoardResponseDto> page = boardRepository.findBoardListDtoByKeyword("재고", PageRequest.of(0, 1));

        assertThat(page.getContent()).extracting(BoardResponseDto::getBoardTitle).containsExactly("RTX 5070 재고");
        assertThat(page.getTotalElements()).isEqualTo(2);
        // 한 글자, 단어 중간도 찾는다
        assertThat(boardRepository.findBoardListDtoByKeyword("고", PageRequest.of(0, 1)).getTotalElements()).isEqualTo(2);
    }

    @Test
    void 작성자가_탈퇴한_글도_목록_검색_상세에_나온다() {
        em.getEntityManager().createNativeQuery("UPDATE board SET member_code = NULL WHERE board_title = '파워 질문'").executeUpdate();

        BoardResponseDto listed = boardRepository.findBoardListDto(PageRequest.of(0, 1)).getContent().get(0);
        assertThat(listed.getBoardTitle()).isEqualTo("파워 질문");
        assertThat(listed.getNickname()).isEqualTo("탈퇴한 회원");
        assertThat(boardRepository.findBoardListDtoByKeyword("파워", PageRequest.of(0, 1)).getContent()).hasSize(1);
        BoardResponseDto detail = boardRepository.findBoardResponseDtoByBoardId(listed.getBoardId());
        assertThat(detail.getNickname()).isEqualTo("탈퇴한 회원");
        assertThat(detail.markMine("a@test.com").isMine()).isFalse();
    }
}
