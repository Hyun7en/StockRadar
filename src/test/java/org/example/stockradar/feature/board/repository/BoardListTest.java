package org.example.stockradar.feature.board.repository;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.example.stockradar.feature.board.entity.BoardContent;
import org.example.stockradar.feature.board.repository.BoardRepository.ModelCount;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 개수를 따로 세는 쿼리가 목록과 같은 조건인지 실제 MySQL에서 확인한다 (#154, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class BoardListTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired TestEntityManager em;
    @Autowired BoardRepository boardRepository;

    @BeforeEach
    void setUp() {
        Member member = em.persist(new Member("a@test.com", "pw", "작성자", null, Role.MEMBER));
        for (Board board : new Board[]{
                board(member, "RTX 5060 재고", BoardCategory.RESTOCK, "rtx5060"),
                board(member, "RTX 5070 재고", BoardCategory.RESTOCK, "rtx5070"),
                board(member, "파워 질문", BoardCategory.QUESTION, "rtx5070"),
                board(member, "지운 재고 글", BoardCategory.RESTOCK, "rtx5070")}) {
            board.addBoardContent(BoardContent.builder().content("내용").build());
            em.persist(board);
            em.flush();
        }
        em.getEntityManager().createNativeQuery("UPDATE board SET deleted_at = NOW(6) WHERE board_title = '지운 재고 글'").executeUpdate();
        // 만든 시각이 겹치지 않게 벌려 둔다
        em.getEntityManager().createNativeQuery("UPDATE board SET created_at = TIMESTAMPADD(MINUTE, board_id, '2026-01-01')").executeUpdate();
        em.clear();
    }

    private static Board board(Member member, String title, BoardCategory category, String model) {
        return Board.builder().boardTitle(title).member(member).category(category).model(model).build();
    }

    private Page<BoardResponseDto> find(BoardCategory category, String model, String keyword, int size) {
        return boardRepository.findBoardListDto(category, model, keyword, PageRequest.of(0, size));
    }

    @Test
    void 목록과_개수_모두_지운_글을_빼고_최신순이다() {
        Page<BoardResponseDto> page = find(null, null, null, 2);

        assertThat(page.getContent()).extracting(BoardResponseDto::getBoardTitle).containsExactly("파워 질문", "RTX 5070 재고");
        assertThat(page.getTotalElements()).isEqualTo(3);
    }

    @Test
    void 검색_결과와_개수가_같은_조건이다() {
        Page<BoardResponseDto> page = find(null, null, "재고", 1);

        assertThat(page.getContent()).extracting(BoardResponseDto::getBoardTitle).containsExactly("RTX 5070 재고");
        assertThat(page.getTotalElements()).isEqualTo(2);
        // 한 글자, 단어 중간도 찾는다
        assertThat(find(null, null, "고", 1).getTotalElements()).isEqualTo(2);
    }

    @Test
    void 작성자가_탈퇴한_글도_목록_검색_상세에_나온다() {
        em.getEntityManager().createNativeQuery("UPDATE board SET member_code = NULL WHERE board_title = '파워 질문'").executeUpdate();

        BoardResponseDto listed = find(null, null, null, 1).getContent().get(0);
        assertThat(listed.getBoardTitle()).isEqualTo("파워 질문");
        assertThat(listed.getNickname()).isEqualTo("탈퇴한 회원");
        assertThat(find(null, null, "파워", 1).getContent()).hasSize(1);
        BoardResponseDto detail = boardRepository.findBoardResponseDtoByBoardId(listed.getBoardId());
        assertThat(detail.getNickname()).isEqualTo("탈퇴한 회원");
        assertThat(detail.markMine("a@test.com").isMine()).isFalse();
    }

    @Test
    void 말머리와_모델과_검색어를_따로_또_함께_쓴다() {
        assertThat(titles(find(BoardCategory.RESTOCK, null, null, 10))).containsExactly("RTX 5070 재고", "RTX 5060 재고");
        assertThat(titles(find(null, "rtx5070", null, 10))).containsExactly("파워 질문", "RTX 5070 재고");
        assertThat(titles(find(BoardCategory.RESTOCK, "rtx5070", null, 10))).containsExactly("RTX 5070 재고");
        assertThat(titles(find(BoardCategory.RESTOCK, null, "5060", 10))).containsExactly("RTX 5060 재고");
        assertThat(titles(find(BoardCategory.RESTOCK, "rtx5070", "재고", 10))).containsExactly("RTX 5070 재고");
        assertThat(find(BoardCategory.RESTOCK, "rtx5070", "파워", 10)).isEmpty();
        assertThat(find(BoardCategory.REVIEW, null, null, 10)).isEmpty();
        // 개수도 같은 조건으로 센다
        assertThat(find(BoardCategory.RESTOCK, null, null, 1).getTotalElements()).isEqualTo(2);
        assertThat(find(null, "rtx5070", null, 1).getTotalElements()).isEqualTo(2);
    }

    @Test
    void 탈퇴한_회원의_글도_말머리와_모델로_찾는다() {
        em.getEntityManager().createNativeQuery("UPDATE board SET member_code = NULL WHERE board_title = '파워 질문'").executeUpdate();

        assertThat(titles(find(BoardCategory.QUESTION, "rtx5070", "파워", 10))).containsExactly("파워 질문");
    }

    @Test
    void 추적하지_않는_모델이_저장된_글이_있어도_목록과_글이_열린다() {
        em.getEntityManager().createNativeQuery("UPDATE board SET model = 'rtx4070' WHERE board_title = '파워 질문'").executeUpdate();

        BoardResponseDto listed = find(null, null, null, 10).getContent().get(0);
        assertThat(listed.getModel()).isEqualTo("rtx4070");
        assertThat(boardRepository.findBoardResponseDtoByBoardId(listed.getBoardId()).getModel()).isEqualTo("rtx4070");
        assertThat(boardRepository.findByBoardIdAndDeletedAtIsNull(listed.getBoardId())).isPresent();
    }

    private void set(String title, String assignment) {
        em.getEntityManager().createNativeQuery("UPDATE board SET " + assignment + " WHERE board_title = '" + title + "'").executeUpdate();
    }

    private List<BoardResponseDto> popular(LocalDateTime since) {
        return boardRepository.findPopular(since, Limit.of(5));
    }

    @Test
    void 인기글은_추천이_많은_순이고_같으면_최신순이다() {
        LocalDateTime since = LocalDateTime.of(2026, 1, 1, 0, 0);
        assertThat(popular(since)).isEmpty(); // 추천이 없으면 나오지 않는다

        set("RTX 5060 재고", "like_count = 2");
        set("RTX 5070 재고", "like_count = 2");
        set("파워 질문", "like_count = 3, member_code = NULL"); // 탈퇴한 회원의 글도 남긴다
        set("지운 재고 글", "like_count = 9");

        assertThat(popular(since)).extracting(BoardResponseDto::getBoardTitle)
                .containsExactly("파워 질문", "RTX 5070 재고", "RTX 5060 재고");
        assertThat(popular(since).get(0).getLikeCount()).isEqualTo(3L);
        assertThat(popular(since).get(0).getNickname()).isEqualTo("탈퇴한 회원");
        assertThat(boardRepository.findPopular(since, Limit.of(1))).hasSize(1);
    }

    @Test
    void 기간보다_먼저_쓴_글은_인기글에서_뺀다() {
        set("RTX 5060 재고", "like_count = 5, created_at = '2026-01-31 23:59:59.999999'");
        set("RTX 5070 재고", "like_count = 1, created_at = '2026-02-01 00:00:00'");

        assertThat(popular(LocalDateTime.of(2026, 2, 1, 0, 0))).extracting(BoardResponseDto::getBoardTitle)
                .containsExactly("RTX 5070 재고");
    }

    @Test
    void 모델마다_기간_안에_쓴_글을_세고_지운_글과_모델이_없는_글은_뺀다() {
        LocalDateTime since = LocalDateTime.of(2026, 1, 1, 0, 0);
        // 지운 글까지 세면 rtx5070은 3개다
        assertThat(boardRepository.countByModel(since)).containsExactly(new ModelCount("rtx5070", 2), new ModelCount("rtx5060", 1));

        set("RTX 5070 재고", "model = NULL"); // 수가 같으면 최근에 쓴 모델이 먼저다
        assertThat(boardRepository.countByModel(since)).containsExactly(new ModelCount("rtx5070", 1), new ModelCount("rtx5060", 1));

        set("RTX 5060 재고", "created_at = '2025-12-31 23:59:59.999999'");
        assertThat(boardRepository.countByModel(since)).containsExactly(new ModelCount("rtx5070", 1));
    }

    private static List<String> titles(Page<BoardResponseDto> page) {
        return page.map(BoardResponseDto::getBoardTitle).getContent();
    }
}
