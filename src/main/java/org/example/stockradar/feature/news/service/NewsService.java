package org.example.stockradar.feature.news.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.news.dto.NewsDto;
import org.example.stockradar.feature.news.dto.NewsListDto;
import org.example.stockradar.feature.news.dto.NewsRequestDto;
import org.example.stockradar.feature.news.entity.News;
import org.example.stockradar.feature.news.entity.NewsCategory;
import org.example.stockradar.feature.news.repository.NewsRepository;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.PageResponse;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

/** 테크 뉴스 (#271, ADR 0028). 기사 주소에 접속하지 않는다 */
@Service
@RequiredArgsConstructor
public class NewsService {

    private final NewsRepository newsRepository;
    private final TransactionTemplate transactionTemplate;

    /** 크게 보이는 뉴스와, 그것을 뺀 최신순 목록. 모델로 찾으면 크게 보이는 것도 목록에 넣는다. category와 model은 null이면 거르지 않는다 */
    @Transactional(readOnly = true)
    public NewsListDto findNews(NewsCategory category, String model, Pageable pageable) {
        NewsDto featured = model != null ? null : newsRepository.findFirstByFeaturedTrue().map(NewsDto::of).orElse(null);
        return new NewsListDto(featured, PageResponse.of(newsRepository.findList(category, model, pageable).map(NewsDto::of)));
    }

    /** 관리자의 올린 뉴스 목록. 크게 보이는 것도 들어 있다 */
    @Transactional(readOnly = true)
    public Page<NewsDto> findAll(Pageable pageable) {
        return newsRepository.findAllByOrderByNewsIdDesc(pageable).map(NewsDto::of);
    }

    /** 같은 주소를 이미 올렸으면 409 (유일 키) */
    public void add(NewsRequestDto request) {
        String model = toSlug(request.model());
        write(request.featured(), () -> {
            News news = News.builder().createdAt(LocalDateTime.now()).build();
            news.write(request, model);
            newsRepository.save(news);
        });
    }

    /** 고쳐도 올린 때와 목록의 순서는 그대로다. 주소가 다른 뉴스와 같으면 409 (#359) */
    public void edit(Long newsId, NewsRequestDto request) {
        String model = toSlug(request.model());
        write(request.featured(), () -> {
            findLocked(newsId).write(request, model);
            newsRepository.flush();
        });
    }

    /** 이미 그 상태여도 성공이다 (#359) */
    public void setFeatured(Long newsId, boolean featured) {
        write(featured, () -> findLocked(newsId).setFeatured(featured));
    }

    /**
     * 크게 보일 뉴스를 쓸 때는 앞의 것을 먼저 내린다. featured에 색인이 없어 UPDATE가 모든 줄을 차례로 잠그므로,
     * 동시에 써도 하나씩 처리되어 크게 보이는 뉴스가 둘이 되지 않는다
     */
    private void write(boolean featured, Runnable change) {
        Runnable inTransaction = () -> transactionTemplate.executeWithoutResult(status -> {
            if (featured) {
                newsRepository.clearFeatured();
            }
            change.run();
        });
        try {
            try {
                inTransaction.run();
            } catch (CannotAcquireLockException e) {
                // 뉴스가 하나도 없을 때 크게 보일 뉴스를 동시에 올리면 하나가 교착으로 되돌려진다. 다시 하면 앞의 것을 보고 끝난다
                inTransaction.run();
            }
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.DUPLICATE_NEWS);
        }
    }

    private News findLocked(Long newsId) {
        return newsRepository.findByNewsId(newsId).orElseThrow(() -> new BusinessException(ErrorCode.NEWS_NOT_FOUND));
    }

    /** 쓸 때만 추적 모델인지 확인한다. 이미 저장된 값은 나중에 추적 모델에서 빠져도 그대로 읽는다 */
    private static String toSlug(String model) {
        if (model == null) {
            return null;
        }
        return TrackedModel.fromSlug(model).map(TrackedModel::getSlug)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT, "추적하지 않는 모델입니다."));
    }

    @Transactional
    public void delete(Long newsId) {
        if (newsRepository.deleteByNewsId(newsId) == 0) {
            throw new BusinessException(ErrorCode.NEWS_NOT_FOUND);
        }
    }
}
