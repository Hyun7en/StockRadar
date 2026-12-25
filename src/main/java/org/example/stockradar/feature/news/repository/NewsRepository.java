package org.example.stockradar.feature.news.repository;

import org.example.stockradar.feature.news.entity.News;
import org.example.stockradar.feature.news.entity.NewsCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface NewsRepository extends JpaRepository<News, Long> {

    Optional<News> findFirstByFeaturedTrue();

    /** 크게 보이는 뉴스를 뺀 최신순 목록. category가 null이면 모두 */
    @Query("SELECT n FROM News n WHERE n.featured = false AND (:category IS NULL OR n.category = :category) ORDER BY n.newsId DESC")
    Page<News> findList(@Param("category") NewsCategory category, Pageable pageable);

    /** 크게 보이는 것까지 모두, 최신순 */
    Page<News> findAllByOrderByNewsIdDesc(Pageable pageable);

    @Modifying
    @Query("UPDATE News n SET n.featured = false WHERE n.featured = true")
    void clearFeatured();

    /** 이미 지웠으면 0 */
    @Modifying
    @Query("DELETE FROM News n WHERE n.newsId = :newsId")
    int deleteByNewsId(@Param("newsId") Long newsId);
}
