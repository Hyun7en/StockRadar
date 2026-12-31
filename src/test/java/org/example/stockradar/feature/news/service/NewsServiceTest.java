package org.example.stockradar.feature.news.service;

import org.example.stockradar.feature.news.dto.NewsDto;
import org.example.stockradar.feature.news.dto.NewsListDto;
import org.example.stockradar.feature.news.dto.NewsRequestDto;
import org.example.stockradar.feature.news.entity.NewsCategory;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 테크 뉴스 (#271). 유일 키와 동시에 올리기까지 보도록 실제 MySQL에서 커밋한다 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(NewsService.class)
class NewsServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired NewsService newsService;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM news");
    }

    @Test
    void 최신순으로_10개씩_나누고_분류로_거른다() {
        IntStream.rangeClosed(1, 12).forEach(i -> newsService.add(news("n" + i, i % 2 == 0 ? NewsCategory.AI : NewsCategory.NEWS, false)));

        NewsListDto first = newsService.findNews(null, null, PageRequest.of(0, 10));
        assertThat(first.featured()).isNull();
        assertThat(titles(first)).hasSize(10).startsWith("n12", "n11").endsWith("n3");
        assertThat(first.news().totalPages()).isEqualTo(2);
        assertThat(titles(newsService.findNews(null, null, PageRequest.of(1, 10)))).containsExactly("n2", "n1");
        assertThat(titles(newsService.findNews(NewsCategory.AI, null, PageRequest.of(0, 10)))).containsExactly("n12", "n10", "n8", "n6", "n4", "n2");
        assertThat(titles(newsService.findNews(NewsCategory.COMPARE, null, PageRequest.of(0, 10)))).isEmpty();
    }

    @Test
    void 크게_보이는_뉴스는_따로_주고_새로_고르면_앞의_것은_보통_뉴스가_된다() {
        newsService.add(news("a", NewsCategory.GUIDE, true));
        newsService.add(news("b", NewsCategory.NEWS, false));

        NewsListDto list = newsService.findNews(NewsCategory.NEWS, null, PageRequest.of(0, 10));
        assertThat(list.featured().title()).isEqualTo("a"); // 다른 분류를 골라도 그대로다
        assertThat(titles(list)).containsExactly("b");
        assertThat(titles(newsService.findNews(null, null, PageRequest.of(0, 10)))).containsExactly("b");
        assertThat(newsService.findAll(PageRequest.of(0, 10)).map(NewsDto::title)).containsExactly("b", "a");

        newsService.add(news("c", NewsCategory.NEWS, true));

        list = newsService.findNews(null, null, PageRequest.of(0, 10));
        assertThat(list.featured().title()).isEqualTo("c");
        assertThat(titles(list)).containsExactly("b", "a");
    }

    @Test
    void 같은_주소는_한_번만_올리고_실패하면_크게_보이는_뉴스도_그대로다() {
        newsService.add(news("a", NewsCategory.NEWS, false));
        newsService.add(news("b", NewsCategory.NEWS, true));

        assertDuplicate(() -> newsService.add(news("a", NewsCategory.AI, true)));
        assertThat(newsService.findNews(null, null, PageRequest.of(0, 10)).featured().title()).isEqualTo("b");

        newsService.add(news("A", NewsCategory.NEWS, false)); // 대소문자가 다르면 다른 주소다
        assertThat(newsService.findAll(PageRequest.of(0, 10)).getTotalElements()).isEqualTo(3);
    }

    @Test
    void 지우면_사라지고_이미_지웠으면_404다() {
        newsService.add(news("a", NewsCategory.NEWS, true));
        Long id = newsService.findNews(null, null, PageRequest.of(0, 10)).featured().newsId();

        newsService.delete(id);

        assertThat(newsService.findNews(null, null, PageRequest.of(0, 10)).featured()).isNull();
        assertThatThrownBy(() -> newsService.delete(id))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NEWS_NOT_FOUND));
        newsService.add(news("a", NewsCategory.NEWS, false)); // 지운 주소는 다시 올릴 수 있다
    }

    @Test
    void 고치면_값만_바뀌고_올린_때와_순서는_그대로다() {
        newsService.add(news("a", NewsCategory.NEWS, false));
        newsService.add(news("b", NewsCategory.NEWS, false));
        NewsDto before = find("a");
        jdbc.update("UPDATE news SET created_at = '2026-12-01 09:00:00' WHERE news_id = ?", before.newsId());

        newsService.edit(before.newsId(), new NewsRequestDto("https://example.com/a", "고친 제목", "예시 매체 B", NewsCategory.GUIDE, "고친 소개",
                "RTX5070", LocalDate.of(2026, 12, 1), List.of("첫 줄", " ", " 둘째 줄 "), false));

        List<NewsDto> all = newsService.findAll(PageRequest.of(0, 10)).getContent();
        assertThat(all).extracting(NewsDto::title).containsExactly("b", "고친 제목");
        assertThat(all.get(1)).isEqualTo(new NewsDto(before.newsId(), "https://example.com/a", "고친 제목", "예시 매체 B", NewsCategory.GUIDE,
                "고친 소개", "rtx5070", "RTX 5070", LocalDate.of(2026, 12, 1), List.of("첫 줄", "둘째 줄"), false, LocalDateTime.of(2026, 12, 1, 9, 0)));
    }

    @Test
    void 다른_뉴스의_주소로_고치면_409이고_아무것도_바뀌지_않는다() {
        newsService.add(news("a", NewsCategory.NEWS, true));
        newsService.add(news("b", NewsCategory.NEWS, false));

        assertDuplicate(() -> newsService.edit(find("b").newsId(), news("a", NewsCategory.AI, true)));

        assertThat(find("b").category()).isEqualTo(NewsCategory.NEWS);
        assertThat(find("a").featured()).isTrue();
    }

    @Test
    void 이미_지운_뉴스를_고치거나_크게_보이게_하면_404이고_크게_보이던_뉴스는_그대로다() {
        newsService.add(news("a", NewsCategory.NEWS, true));
        newsService.add(news("b", NewsCategory.NEWS, false));
        Long gone = find("b").newsId();
        newsService.delete(gone);

        for (Runnable late : List.<Runnable>of(() -> newsService.edit(gone, news("b", NewsCategory.NEWS, true)), () -> newsService.setFeatured(gone, true))) {
            assertThatThrownBy(late::run)
                    .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NEWS_NOT_FOUND));
        }
        assertThat(find("a").featured()).isTrue();
    }

    @Test
    void 크게_보이기를_켜면_앞의_것은_내려가고_이미_그_상태여도_된다() {
        newsService.add(news("a", NewsCategory.NEWS, true));
        newsService.add(news("b", NewsCategory.NEWS, false));

        newsService.setFeatured(find("b").newsId(), true);
        newsService.setFeatured(find("b").newsId(), true);
        assertThat(find("a").featured()).isFalse();
        assertThat(find("b").featured()).isTrue();

        newsService.setFeatured(find("b").newsId(), false);
        newsService.setFeatured(find("b").newsId(), false);
        assertThat(newsService.findNews(null, null, PageRequest.of(0, 10)).featured()).isNull();

        // 고치기의 featured도 같은 규칙이다
        newsService.setFeatured(find("a").newsId(), true);
        newsService.edit(find("b").newsId(), news("b", NewsCategory.NEWS, true));
        assertThat(find("a").featured()).isFalse();
        assertThat(find("b").featured()).isTrue();
    }

    @RepeatedTest(5)
    void 크게_보이기를_동시에_켜거나_고쳐도_하나만_크게_보인다() throws Exception {
        for (String name : List.of("a", "b", "c")) {
            newsService.add(news(name, NewsCategory.NEWS, false));
        }
        Long a = find("a").newsId();
        Long b = find("b").newsId();
        Long c = find("c").newsId();

        assertThat(together(List.of(() -> newsService.setFeatured(a, true), () -> newsService.setFeatured(b, true),
                () -> newsService.edit(c, news("c", NewsCategory.AI, true))))).isEmpty();

        assertThat(newsService.findAll(PageRequest.of(0, 10)).getContent()).filteredOn(NewsDto::featured).hasSize(1);
    }

    @Test
    void 모델로_찾으면_크게_보이는_뉴스도_넣고_없는_모델이면_비어_있다() {
        newsService.add(newsOf("a", "rtx5070", true));
        newsService.add(newsOf("b", "rtx5080", false));
        newsService.add(newsOf("c", "rtx5070", false));
        newsService.add(news("d", NewsCategory.NEWS, false));

        NewsListDto found = newsService.findNews(null, "rtx5070", PageRequest.of(0, 10));
        assertThat(found.featured()).isNull();
        assertThat(titles(found)).containsExactly("c", "a");
        assertThat(titles(newsService.findNews(NewsCategory.AI, "rtx5070", PageRequest.of(0, 10)))).isEmpty();
        assertThat(titles(newsService.findNews(null, "없는모델", PageRequest.of(0, 10)))).isEmpty();
        assertThat(titles(newsService.findNews(null, null, PageRequest.of(0, 10)))).containsExactly("d", "c", "b");
    }

    @Test
    void 추적하지_않는_모델은_올릴_수_없고_나중에_빠진_모델은_이름_없이_보인다() {
        assertThatThrownBy(() -> newsService.add(newsOf("a", "gtx1080", false)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));

        newsService.add(newsOf("a", " ", false)); // 고르지 않으면 빈 글자가 온다
        assertThat(find("a").model()).isNull();
        jdbc.update("UPDATE news SET model = 'gtx1080'");
        assertThat(find("a").model()).isEqualTo("gtx1080");
        assertThat(find("a").modelName()).isNull();
    }

    /** 뉴스가 하나도 없을 때가 가장 어렵다: 잠글 줄이 없어 서로 기다리다 교착이 된다 */
    @RepeatedTest(5)
    void 같은_주소를_동시에_올려도_하나만_남고_나머지는_409다() throws Exception {
        List<Throwable> failures = addTogether(List.of(news("a", NewsCategory.NEWS, true), news("a", NewsCategory.NEWS, true), news("a", NewsCategory.NEWS, true)));

        assertThat(failures).hasSize(2).allSatisfy(e -> assertThat(e)
                .isInstanceOfSatisfying(BusinessException.class, b -> assertThat(b.getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_NEWS)));
        assertThat(newsService.findAll(PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);
    }

    @RepeatedTest(5)
    void 크게_보일_뉴스를_동시에_올려도_하나만_크게_보인다() throws Exception {
        assertThat(addTogether(List.of(news("a", NewsCategory.NEWS, true), news("b", NewsCategory.NEWS, true)))).isEmpty();
        assertThat(addTogether(List.of(news("c", NewsCategory.NEWS, true), news("d", NewsCategory.NEWS, true), news("e", NewsCategory.NEWS, true)))).isEmpty();

        assertThat(newsService.findAll(PageRequest.of(0, 10)).getContent()).hasSize(5).filteredOn(NewsDto::featured).hasSize(1);
    }

    private List<Throwable> addTogether(List<NewsRequestDto> requests) throws Exception {
        return together(requests.stream().<Runnable>map(request -> () -> newsService.add(request)).toList());
    }

    /** 함께 부르고 실패한 이유를 모은다 */
    private static List<Throwable> together(List<Runnable> calls) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Throwable> failures = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(calls.size());
        try {
            List<Future<Throwable>> results = calls.stream().map(call -> pool.submit(() -> {
                start.await();
                try {
                    call.run();
                    return (Throwable) null;
                } catch (RuntimeException e) {
                    return e;
                }
            })).toList();
            start.countDown();
            for (Future<Throwable> result : results) {
                if (result.get() != null) {
                    failures.add(result.get());
                }
            }
        } finally {
            pool.shutdown();
        }
        return failures;
    }

    private NewsDto find(String name) {
        return newsService.findAll(PageRequest.of(0, 10)).stream().filter(n -> n.url().endsWith("/" + name)).findFirst().orElseThrow();
    }

    private static NewsRequestDto newsOf(String name, String model, boolean featured) {
        return new NewsRequestDto("https://example.com/" + name, name, "예시 매체 A", NewsCategory.NEWS, "소개", model, LocalDate.of(2026, 12, 30), null, featured);
    }

    private static NewsRequestDto news(String name, NewsCategory category, boolean featured) {
        return new NewsRequestDto("https://example.com/" + name, name, "예시 매체 A", category, "소개", null, LocalDate.of(2026, 12, 30), List.of(), featured);
    }

    private static List<String> titles(NewsListDto list) {
        return list.news().content().stream().map(NewsDto::title).toList();
    }

    private static void assertDuplicate(Runnable add) {
        assertThatThrownBy(add::run)
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_NEWS));
    }
}
