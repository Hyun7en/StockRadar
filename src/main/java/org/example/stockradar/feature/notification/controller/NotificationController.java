package org.example.stockradar.feature.notification.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.example.stockradar.config.OpenApiConfig;
import org.springframework.web.bind.annotation.ResponseStatus;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.dto.InterestProductRequestDto;
import org.example.stockradar.feature.notification.dto.InterestProductResponseDto;
import org.example.stockradar.feature.notification.dto.NotificationSettingsDto;
import org.example.stockradar.feature.notification.dto.TargetPriceRequestDto;
import org.example.stockradar.feature.notification.dto.TrackedProductDto;
import org.example.stockradar.feature.notification.service.InterestProductService;
import org.example.stockradar.feature.notification.service.NotificationService;
import org.example.stockradar.feature.notification.service.NotificationSettingService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.response.ApiResponse;
import org.example.stockradar.global.response.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * @author Hyun7en
 */

@Tag(name = "관심상품·알림", description = "관심상품 등록·조회·삭제와 채널별 알림 설정 (로그인 필요)")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/members/me")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final NotificationSettingService notificationSettingService;
    private final InterestProductService interestProductService;
    private final MemberRepository memberRepository;

    /*
     * 관심 상품 등록 + 알림 전송
     * 예시: 사용자가 관심 상품을 등록하면 해당 정보를 저장하고,
     * 등록 완료 후 알림 이벤트를 생성하여 선택된 채널로 알림을 발송합니다.
     */
    @Operation(summary = "관심상품 등록 (등록 알림 메일 발송)")
    @ResponseStatus(HttpStatus.CREATED) // 문서에 201로 보이게 (실제 상태는 ResponseEntity가 정함)
    @PostMapping("/interests")
    public ResponseEntity<ApiResponse<Void>> registerInterestProduct(@Valid @RequestBody InterestProductRequestDto request, Authentication authentication) {
        String memberId = requireLogin(authentication);

        // 현재 로그인한 회원 정보 조회
        Member member = memberRepository.findByMemberId(memberId);
        // 관심 상품 등록 (동기 처리)
        Long interestProductId = interestProductService.registerInterestProduct(request, member);
        // 관심 상품 등록 후 알림 전송 (비동기 처리)
        notificationService.dispatchNotificationForInterestProduct(interestProductId, request, memberId);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(null, "관심 상품 등록 및 알림 전송 요청 완료"));
    }

    /*
     * 관심 상품 조회
     * 예시: 특정 회원의 관심 상품 목록을 조회합니다.
     */
    @Operation(summary = "내 관심상품 목록")
    @GetMapping("/interests")
    public ResponseEntity<ApiResponse<PageResponse<InterestProductResponseDto>>> getInterestProducts(Authentication authentication, @RequestParam(defaultValue = "0") int page) {
        String memberId = requireLogin(authentication);
        Pageable pageable = PageRequest.of(Math.max(page, 0), 10, Sort.by("createdAt").descending());
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.of(interestProductService.getInterestProductsByMemberId(memberId, pageable))));
    }

    @Operation(summary = "내가 알림 받는 상품의 번호와 목표가 (전부)")
    @GetMapping("/interests/summary")
    public ResponseEntity<ApiResponse<List<TrackedProductDto>>> getTrackedProducts(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(interestProductService.getTrackedProducts(requireLogin(authentication))));
    }

    @Operation(summary = "관심상품 목표가 설정 (null이면 끔)")
    @PutMapping("/interests/{productStoreId}/target-price")
    public ResponseEntity<ApiResponse<Void>> changeTargetPrice(@PathVariable Long productStoreId, @Valid @RequestBody TargetPriceRequestDto request,
                                                               Authentication authentication) {
        interestProductService.changeTargetPrice(productStoreId, requireLogin(authentication), request.targetPrice());
        return ResponseEntity.ok(ApiResponse.ok(null, "목표가를 저장했습니다."));
    }

    /*
     * 관심 상품 삭제
     * 발송 이력(notification_log)은 판매처 상품 기준이라 함께 지우지 않습니다.
     */
    @Operation(summary = "관심상품 삭제")
    @DeleteMapping("/interests/{productStoreId}")
    public ResponseEntity<ApiResponse<Void>> deleteInterestProduct(@PathVariable Long productStoreId, Authentication authentication) {
        String memberId = requireLogin(authentication);
        interestProductService.deleteInterestProduct(productStoreId, memberId);
        return ResponseEntity.ok(ApiResponse.ok(null, "관심 상품 삭제 완료"));
    }

    /**
     * 사용자 알림 채널 설정
     * 예시: 사용자가 재고 변경을 수신 받을 알림 채널을 설정합니다.
     */
    @Operation(summary = "알림 채널 설정 저장")
    @PutMapping("/notification-settings")
    public ResponseEntity<ApiResponse<Void>> updateSettings(@RequestBody NotificationSettingsDto settingsDto, Authentication authentication) {
        String memberId = requireLogin(authentication);
        notificationSettingService.updateSettings(memberId, settingsDto);
        return ResponseEntity.ok(ApiResponse.ok(null, "알림 설정이 업데이트되었습니다."));
    }

    /**
     * 사용자 알림 채널 불러오기
     * 예시: 사용자가 설정한 알림 채널을 화면에 고정시키기 위해 사용합니다.
     */
    @Operation(summary = "알림 채널 설정 조회")
    @GetMapping("/notification-settings")
    public ResponseEntity<ApiResponse<NotificationSettingsDto>> readSettings(Authentication authentication) {
        String memberId = requireLogin(authentication);
        NotificationSettingsDto settings = notificationSettingService.getNotificationSettings(memberId);
        return ResponseEntity.ok(ApiResponse.ok(settings));
    }

    private String requireLogin(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "로그인 해주세요.");
        }
        return authentication.getName();
    }
}
