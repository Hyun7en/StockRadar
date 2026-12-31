package org.example.stockradar.feature.news.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.news.entity.News;
import org.example.stockradar.feature.news.entity.NewsCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface NewsRepository extends JpaRepository<News, Long> {

    Optional<News> findFirstByFeaturedTrue();

    /** 크게 보이는 뉴스를 뺀 최신순 목록. 모델로 찾으면 크게 보이는 것도 넣는다. category와 model은 null이면 거르지 않는다 */
    @Query("""
            SELECT n FROM News n
            WHERE (:category IS NULL OR n.category = :category)
              AND ((:model IS NULL AND n.featured = false) OR n.model = :model)
            ORDER BY n.newsId DESC""")
    Page<News> findList(@Param("category") NewsCategory category, @Param("model") String model, Pageable pageable);

    /** 크게 보이는 것까지 모두, 최신순 */
    Page<News> findAllByOrderByNewsIdDesc(Pageable pageable);

    /** 고치는 동안 지우거나 고치는 다른 요청을 기다리게 한다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<News> findByNewsId(Long newsId);

    @Modifying
    @Query("UPDATE News n SET n.featured = false WHERE n.featured = true")
    void clearFeatured();

    /** 이미 지웠으면 0 */
    @Modifying
    @Query("DELETE FROM News n WHERE n.newsId = :newsId")
    int deleteByNewsId(@Param("newsId") Long newsId);
}
