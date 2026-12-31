package org.example.stockradar.feature.board.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.config.OpenApiConfig;
import org.example.stockradar.feature.board.dto.BoardImageDto;
import org.example.stockradar.feature.board.image.BoardImageService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.io.IOException;
import java.util.UUID;

/** 글에 붙이는 사진 API (#275). 올리기는 회원만, 보기는 공개 */
@Tag(name = "게시판 사진", description = "올리기는 회원만, 보기는 공개. 글에 붙이는 것은 글 작성·수정의 imageIds로 한다")
@RestController
@RequestMapping("/api/v1/images")
@RequiredArgsConstructor
public class BoardImageController {

    private final BoardImageService imageService;

    /**
     * 파일을 메서드 인자로 받으면 여기에 오기 전에 다 읽는다. 횟수를 먼저 세고 읽도록 요청째 받는다
     * (spring.servlet.multipart.resolve-lazily). 한도를 넘은 파일은 getFile에서 거절된다
     */
    @Operation(summary = "사진 올리기 (회원만, 한 장씩)",
            description = "JPEG만, 3MB와 2000×2000까지, 1시간에 20번. 24시간 안에 글에 붙이지 않으면 지운다")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(
            mediaType = MediaType.MULTIPART_FORM_DATA_VALUE, schema = @Schema(implementation = UploadForm.class)))
    @SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
    @ResponseStatus(HttpStatus.CREATED) // 문서에 201로 보이게 (실제 상태는 ResponseEntity가 정함)
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<BoardImageDto>> upload(MultipartHttpServletRequest request,
                                                             Authentication authentication) throws IOException {
        String memberId = authentication.getName();
        imageService.countUpload(memberId);
        MultipartFile file = request.getFile("file");
        if (file == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "사진 파일을 넣어 주세요.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(imageService.upload(memberId, file)));
    }

    /** 캐시 금지 헤더를 기본값 그대로 둬서, 글을 지우면 바로 보이지 않는다 (ADR 0019, 0029) */
    @Operation(summary = "사진 보기 (지우지 않은 글에 붙은 사진만)")
    @GetMapping(value = "/{imageId}", produces = MediaType.IMAGE_JPEG_VALUE)
    public ResponseEntity<Resource> getImage(@PathVariable UUID imageId) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(new FileSystemResource(imageService.findFile(imageId)));
    }

    /** 캐시 금지 헤더는 원본과 같다 */
    @Operation(summary = "작은 사진 보기 (글 목록용, 긴 쪽 240px까지)", description = "볼 수 있는 때는 원본과 같다")
    @GetMapping(value = "/{imageId}/small", produces = MediaType.IMAGE_JPEG_VALUE)
    public ResponseEntity<Resource> getSmallImage(@PathVariable UUID imageId) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(new FileSystemResource(imageService.findSmallFile(imageId)));
    }

    /** API 문서용 */
    record UploadForm(@Schema(type = "string", format = "binary") String file) {
    }
}
