package org.example.stockradar.feature.news.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.news.dto.NewsListDto;
import org.example.stockradar.feature.news.entity.NewsCategory;
import org.example.stockradar.feature.news.service.NewsService;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 테크 뉴스 (#271). 로그인하지 않아도 본다 */
@Tag(name = "뉴스", description = "기사 링크와 한 줄 소개 (공개)")
@RestController
@RequestMapping("/api/v1/news")
@RequiredArgsConstructor
public class NewsController {

    private static final int PAGE_SIZE = 9; // 넓은 화면에서 세 칸씩 세 줄

    private final NewsService newsService;

    @Operation(summary = "뉴스 목록 (최신순)", description = "category(분류)와 model(모델의 slug)은 선택이다. 크게 보이는 뉴스는 분류나 쪽과 관계없이 featured에 따로 주고 목록에서는 뺀다. "
            + "model이 있으면 featured는 null이고 크게 보이는 뉴스도 목록에 넣는다. 없는 모델이면 빈 목록이다")
    @GetMapping
    public ResponseEntity<ApiResponse<NewsListDto>> getNews(@RequestParam(required = false) NewsCategory category,
                                                           @RequestParam(required = false) String model,
                                                           @RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok(ApiResponse.ok(newsService.findNews(category, model, PageRequest.of(Math.max(page, 0), PAGE_SIZE))));
    }
}
