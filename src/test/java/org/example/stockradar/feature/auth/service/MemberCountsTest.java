package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.dto.MemberCountsDto;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.Comments;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.example.stockradar.feature.product.StockFreshness;
import org.example.stockradar.feature.product.entity.Category;
import org.example.stockradar.feature.product.entity.Product;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.product.entity.Store;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 헤더 메뉴의 숫자를 실제 MySQL에서 확인한다 (#322, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class MemberCountsTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired MemberRepository memberRepository;
    @Autowired TestEntityManager em;

    private final LocalDateTime now = LocalDateTime.now().withNano(0);

    private Member member(String name) {
        return em.persist(new Member(name + "@test.com", "pw", name, null, Role.MEMBER));
    }

    private void track(Member member, int no, int availability, LocalDateTime checkedAt) {
        Store store = em.persist(Store.builder().name("예시몰 " + no).build());
        Category category = em.persist(Category.builder().categoryName("분류 " + no).build());
        Product product = em.persist(Product.builder().productName("RTX 5070 " + no).modelName("m" + no).category(category).build());
        ProductStore ps = em.persist(ProductStore.builder().product(product).store(store).productUrl("https://x/" + no)
                .availability(availability).currentPrice(900_000L).lastUpdated(checkedAt).build());
        em.persist(InterestProduct.builder().member(member).productStore(ps).build());
    }

    private Board board(Member member, boolean deleted) {
        return em.persist(Board.builder().boardTitle("글").member(member).deletedAt(deleted ? now : null).build());
    }

    private void comment(Member member, Board board, boolean deleted) {
        em.persist(Comments.builder().content("댓글").member(member).board(board).deletedAt(deleted ? now : null).build());
    }

    @Test
    void 내_것만_세고_지운_것과_지운_글의_댓글과_오래_확인하지_못한_재고는_뺀다() {
        Member me = member("me");
        Member other = member("other");
        track(me, 1, 1, now);
        track(me, 2, 0, now);
        track(me, 3, 1, now.minusHours(1));
        track(me, 4, 1, now.minusHours(3));
        track(other, 5, 1, now);
        Board mine = board(me, false);
        board(me, true);
        Board theirs = board(other, false);
        comment(me, mine, false);
        comment(me, theirs, false);
        comment(me, theirs, true);
        comment(me, board(other, true), false);
        comment(other, mine, false);
        em.flush();

        assertThat(memberRepository.countMine("me@test.com", StockFreshness.freshSince())).contains(new MemberCountsDto(4, 2, 1, 2));
        assertThat(memberRepository.countMine("other@test.com", StockFreshness.freshSince())).contains(new MemberCountsDto(1, 1, 1, 1));
    }

    @Test
    void 아무것도_없으면_모두_0이고_없는_회원이면_비어_있다() {
        member("new");
        em.flush();

        assertThat(memberRepository.countMine("new@test.com", StockFreshness.freshSince())).contains(new MemberCountsDto(0, 0, 0, 0));
        assertThat(memberRepository.countMine("nobody@test.com", StockFreshness.freshSince())).isEmpty();
    }
}
