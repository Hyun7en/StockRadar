package org.example.stockradar.feature.customerInquiryprocessing.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.CustomerInquiry.entity.CustomerInquiry;
import org.example.stockradar.feature.CustomerInquiry.repository.CustomerInquiryRepository;
import org.example.stockradar.feature.auth.service.SmtpMailService;
import org.example.stockradar.feature.customerInquiryprocessing.dto.CustomerInquiryProcessingRequestDto;
import org.example.stockradar.feature.customerInquiryprocessing.dto.CustomerInquiryProcessingResponseDto;
import org.example.stockradar.feature.customerInquiryprocessing.entity.CustomerInquiryProcessing;
import org.example.stockradar.feature.customerInquiryprocessing.repository.CustomerInquiryProcessingRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerInquiryProcessingService {
    public final CustomerInquiryRepository customerInquiryRepository;

    @Autowired
    private SmtpMailService mailService;

    @Autowired
    private CustomerInquiryProcessingRepository processingRepository;

    public List<CustomerInquiryProcessingResponseDto> getInqueryList() {
        // 상태가 0인 미처리 문의만 조회
        List<CustomerInquiry> inquiries = customerInquiryRepository.findByInquiryStatus(0);

        return inquiries.stream()
                .map(inquiry -> CustomerInquiryProcessingResponseDto.builder()
                        .inquiryId(inquiry.getInquiryId())
                        .inquiryTitle(inquiry.getInquiryTitle())
                        .inquiryCategory(inquiry.getInquiryCategory())
                        .inquiryStatus(inquiry.getInquiryStatus())
                        .createdAt(inquiry.getCreatedAt())
                        .memberEmail(inquiry.getMember() != null ? inquiry.getMember().getMemberId() : "Unknown")
                        .build())
                .collect(Collectors.toList());
    }

    public CustomerInquiryProcessingResponseDto getInquiryById(Long inquiryId) {
        // 문의 ID로 엔티티 조회
        Optional<CustomerInquiry> inquiryOptional = customerInquiryRepository.findById(inquiryId);

        if (inquiryOptional.isEmpty()) {
            throw new BusinessException(ErrorCode.INQUIRY_NOT_FOUND);
        }

        CustomerInquiry inquiry = inquiryOptional.get();

        // DTO로 변환하여 반환
        return CustomerInquiryProcessingResponseDto.builder()
                .inquiryId(inquiry.getInquiryId())
                .inquiryTitle(inquiry.getInquiryTitle())
                .inquiryContent(inquiry.getInquiryContent())
                .inquiryCategory(inquiry.getInquiryCategory())
                .inquiryStatus(inquiry.getInquiryStatus())
                .createdAt(inquiry.getCreatedAt())
                .memberEmail(inquiry.getMember() != null ? inquiry.getMember().getMemberId() : "Unknown")
                .build();
    }

    @Transactional
    public void processInquiry(Long inquiryId, CustomerInquiryProcessingRequestDto requestDto) {
        // 문의 ID로 엔티티 조회
        Optional<CustomerInquiry> inquiryOptional = customerInquiryRepository.findById(inquiryId);

        if (inquiryOptional.isEmpty()) {
            throw new BusinessException(ErrorCode.INQUIRY_NOT_FOUND);
        }

        CustomerInquiry inquiry = inquiryOptional.get();

        // 처리 상태가 아닌 경우에만 처리
        if (inquiry.getInquiryStatus() != 0) { // 0 = 미처리 상태라고 가정
            // 이미 처리된 경우 로그만 남기고 계속 진행
            log.warn("이미 처리된 문의입니다: {}", inquiryId);
        }

        // 문의 상태 업데이트 (1 = 처리 완료 상태로 변경)
        inquiry.setInquiryStatus(1);
        customerInquiryRepository.save(inquiry);

        // 처리 내역 저장
        CustomerInquiryProcessing processing = CustomerInquiryProcessing.builder()
                .processingTitle(requestDto.getProcessingTitle())
                .processingContent(requestDto.getProcessingContent())
                .customerInquiry(inquiry)
                .build();

        processingRepository.save(processing);

        // 이메일 전송
        String memberEmail = inquiry.getMember().getMemberId(); // 이메일 주소

        mailService.sendMail(
                memberEmail,
                requestDto.getProcessingTitle(),
                requestDto.getProcessingContent()
        );

    }
}
