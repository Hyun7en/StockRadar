package org.example.stockradar.feature.news.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.config.OpenApiConfig;
import org.example.stockradar.feature.news.dto.NewsDto;
import org.example.stockradar.feature.news.dto.NewsFeaturedDto;
import org.example.stockradar.feature.news.dto.NewsRequestDto;
import org.example.stockradar.feature.news.service.NewsService;
import org.example.stockradar.global.response.ApiResponse;
import org.example.stockradar.global.response.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 관리자의 뉴스 올리기, 고치기, 지우기 (#271, #359). /api/v1/admin/** 은 SecurityConfig가 ADMIN만 들여보낸다 */
@Tag(name = "관리자 뉴스", description = "뉴스 올리기, 고치기, 지우기 (ADMIN 권한 필요)")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/admin/news")
@RequiredArgsConstructor
public class NewsAdminController {

    private static final int PAGE_SIZE = 10;

    private final NewsService newsService;

    @Operation(summary = "올린 뉴스 목록 (최신순)", description = "크게 보이는 뉴스도 들어 있다")
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<NewsDto>>> getNews(@RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(newsService.findAll(PageRequest.of(Math.max(page, 0), PAGE_SIZE)))));
    }

    @Operation(summary = "뉴스 올리기", description = "주소는 http, https만 받는다. 이미 올린 주소면 409. featured면 앞의 크게 보이는 뉴스는 보통 뉴스가 된다")
    @ResponseStatus(HttpStatus.CREATED) // 문서에 201로 보이게 (실제 상태는 ResponseEntity가 정함)
    @PostMapping
    public ResponseEntity<ApiResponse<Void>> addNews(@Valid @RequestBody NewsRequestDto request) {
        newsService.add(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(null, "뉴스를 올렸습니다."));
    }

    @Operation(summary = "뉴스 고치기", description = "올린 때와 순서는 그대로다. 이미 지웠으면 404, 다른 뉴스의 주소면 409. featured는 올릴 때와 같은 규칙이다")
    @PutMapping("/{newsId}")
    public ResponseEntity<ApiResponse<Void>> editNews(@PathVariable Long newsId, @Valid @RequestBody NewsRequestDto request) {
        newsService.edit(newsId, request);
        return ResponseEntity.ok(ApiResponse.ok(null, "뉴스를 고쳤습니다."));
    }

    @Operation(summary = "크게 보이기 켜고 끄기", description = "켜면 앞의 크게 보이는 뉴스는 보통 뉴스가 된다. 이미 그 상태여도 200, 이미 지웠으면 404")
    @PutMapping("/{newsId}/featured")
    public ResponseEntity<ApiResponse<Void>> setFeatured(@PathVariable Long newsId, @Valid @RequestBody NewsFeaturedDto request) {
        newsService.setFeatured(newsId, request.featured());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @Operation(summary = "뉴스 지우기", description = "이미 지웠으면 404")
    @DeleteMapping("/{newsId}")
    public ResponseEntity<ApiResponse<Void>> deleteNews(@PathVariable Long newsId) {
        newsService.delete(newsId);
        return ResponseEntity.ok(ApiResponse.ok(null, "뉴스를 지웠습니다."));
    }
}
