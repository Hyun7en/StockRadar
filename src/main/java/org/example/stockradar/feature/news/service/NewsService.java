package org.example.stockradar.feature.news.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.news.dto.NewsDto;
import org.example.stockradar.feature.news.dto.NewsListDto;
import org.example.stockradar.feature.news.dto.NewsRequestDto;
import org.example.stockradar.feature.news.entity.News;
import org.example.stockradar.feature.news.entity.NewsCategory;
import org.example.stockradar.feature.news.repository.NewsRepository;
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

    /** 크게 보이는 뉴스와, 그것을 뺀 최신순 목록. category가 null이면 모두 */
    @Transactional(readOnly = true)
    public NewsListDto findNews(NewsCategory category, Pageable pageable) {
        return new NewsListDto(newsRepository.findFirstByFeaturedTrue().map(NewsDto::of).orElse(null),
                PageResponse.of(newsRepository.findList(category, pageable).map(NewsDto::of)));
    }

    /** 관리자의 올린 뉴스 목록. 크게 보이는 것도 들어 있다 */
    @Transactional(readOnly = true)
    public Page<NewsDto> findAll(Pageable pageable) {
        return newsRepository.findAllByOrderByNewsIdDesc(pageable).map(NewsDto::of);
    }

    /** 같은 주소를 이미 올렸으면 409 (유일 키) */
    public void add(NewsRequestDto request) {
        try {
            try {
                save(request);
            } catch (CannotAcquireLockException e) {
                // 뉴스가 하나도 없을 때 크게 보일 뉴스를 동시에 올리면 하나가 교착으로 되돌려진다. 다시 하면 앞의 것을 보고 끝난다
                save(request);
            }
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.DUPLICATE_NEWS);
        }
    }

    /**
     * 크게 보이는 뉴스를 먼저 내리고 넣는다. featured에 색인이 없어 UPDATE가 모든 줄을 차례로 잠그므로,
     * 동시에 올려도 하나씩 처리되어 크게 보이는 뉴스가 둘이 되지 않는다
     */
    private void save(NewsRequestDto request) {
        transactionTemplate.executeWithoutResult(status -> {
            if (request.featured()) {
                newsRepository.clearFeatured();
            }
            newsRepository.save(News.builder()
                    .url(request.url())
                    .title(request.title())
                    .source(request.source())
                    .category(request.category())
                    .summary(request.summary())
                    .featured(request.featured())
                    .createdAt(LocalDateTime.now())
                    .build());
        });
    }

    @Transactional
    public void delete(Long newsId) {
        if (newsRepository.deleteByNewsId(newsId) == 0) {
            throw new BusinessException(ErrorCode.NEWS_NOT_FOUND);
        }
    }
}
