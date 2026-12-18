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
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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

    @Autowired
    private TransactionTemplate transactionTemplate;

    // 문의자(member)를 지연 로딩하므로 트랜잭션 안에서 읽는다 (#129: open-in-view 끔)
    @Transactional(readOnly = true)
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

    @Transactional(readOnly = true)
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

    /**
     * 답변을 저장하고 커밋한 뒤에 문의자에게 메일을 보낸다.
     * 메일이 실패해도 답변은 남기고 false를 돌려준다 (#110: 메일 실패로 답변까지 롤백되던 문제).
     */
    public boolean processInquiry(Long inquiryId, CustomerInquiryProcessingRequestDto requestDto) {
        String memberEmail = transactionTemplate.execute(status -> saveAnswer(inquiryId, requestDto));
        try {
            mailService.sendMail(memberEmail, requestDto.getProcessingTitle(), requestDto.getProcessingContent());
            return true;
        } catch (MailException e) {
            log.warn("문의 {} 답변 메일 발송 실패: {}", inquiryId, e.getClass().getSimpleName()); // 메시지에 주소가 들어갈 수 있어 남기지 않는다
            return false;
        }
    }

    /** 답변 저장과 처리 완료 표시. 메일 받을 주소(회원 ID)를 돌려준다 */
    private String saveAnswer(Long inquiryId, CustomerInquiryProcessingRequestDto requestDto) {
        CustomerInquiry inquiry = customerInquiryRepository.findById(inquiryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INQUIRY_NOT_FOUND));

        // 0 = 미처리. 답변은 문의당 하나라 (inquiry_processing.inquiry_id UNIQUE) 두 번째 답변은 막는다
        if (inquiry.getInquiryStatus() != 0) {
            throw new BusinessException(ErrorCode.INQUIRY_ALREADY_ANSWERED);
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

        return inquiry.getMember().getMemberId(); // 이메일 주소
    }
}
