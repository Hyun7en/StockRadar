package org.example.stockradar.feature.inquiry.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingRequestDto;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingResponseDto;
import org.example.stockradar.feature.inquiry.dto.InquiryAnswerDto;
import org.example.stockradar.feature.inquiry.dto.InquiryAnswerEditDto;
import org.example.stockradar.feature.inquiry.dto.InquiryCountsDto;
import org.example.stockradar.feature.inquiry.entity.CustomerInquiry;
import org.example.stockradar.feature.inquiry.entity.CustomerInquiryProcessing;
import org.example.stockradar.feature.inquiry.entity.InquiryMailStatus;
import org.example.stockradar.feature.inquiry.entity.InquiryStatus;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryProcessingRepository;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryRepository;
import org.example.stockradar.feature.inquiry.service.InquiryAnswerMailer.AnswerMail;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class CustomerInquiryProcessingService {

    /** 이보다 오래 보내는 중이면 앱이 꺼져 못 보낸 것으로 본다. 메일 서버는 단계마다 5초까지만 기다린다 (application.yml) */
    private static final Duration SENDING_LIMIT = Duration.ofMinutes(5);

    private final CustomerInquiryRepository customerInquiryRepository;
    private final CustomerInquiryProcessingRepository processingRepository;
    private final ApplicationEventPublisher events;

    // 문의자(member)를 지연 로딩하므로 트랜잭션 안에서 읽는다 (#129: open-in-view 끔)
    @Transactional(readOnly = true)
    public List<CustomerInquiryProcessingResponseDto> getInquiryList() {
        return customerInquiryRepository.findByInquiryStatus(InquiryStatus.WAITING).stream()
                .map(inquiry -> toDto(inquiry, null).inquiryContent(null).build())
                .toList();
    }

    /** 처리한 문의. 최근에 답변한 것부터 (#336) */
    @Transactional(readOnly = true)
    public Page<CustomerInquiryProcessingResponseDto> getAnsweredInquiries(Pageable pageable) {
        return processingRepository.findAllByOrderByFinishTimeDescProcessingIdDesc(pageable)
                .map(processing -> toDto(processing.getCustomerInquiry(), processing).build());
    }

    @Transactional(readOnly = true)
    public long countWaiting() {
        return customerInquiryRepository.countByInquiryStatus(InquiryStatus.WAITING);
    }

    @Transactional(readOnly = true)
    public InquiryCountsDto getCounts() {
        return new InquiryCountsDto(countWaiting(),
                processingRepository.countMailFailed(sendingSince(LocalDateTime.now())));
    }

    @Transactional(readOnly = true)
    public CustomerInquiryProcessingResponseDto getInquiryById(Long inquiryId) {
        CustomerInquiry inquiry = customerInquiryRepository.findById(inquiryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INQUIRY_NOT_FOUND));
        return toDto(inquiry, processingRepository.findByCustomerInquiryInquiryId(inquiryId).orElse(null)).build();
    }

    /** 답변을 저장한다. 메일은 커밋한 뒤에 뒤에서 보내므로 기다리지 않는다 (#336) */
    @Transactional
    public CustomerInquiryProcessingResponseDto processInquiry(Long inquiryId, CustomerInquiryProcessingRequestDto requestDto) {
        CustomerInquiry inquiry = lock(inquiryId);

        // 답변은 문의당 하나라 (inquiry_processing.inquiry_id UNIQUE) 두 번째 답변은 막는다
        if (inquiry.getInquiryStatus() != InquiryStatus.WAITING) {
            throw new BusinessException(ErrorCode.INQUIRY_ALREADY_ANSWERED);
        }
        // 답변을 쓰는 사이 문의가 바뀌었으면 고친 문의를 보고 다시 답하게 한다 (#342)
        if (!Objects.equals(inquiry.getUpdatedAt(), requestDto.getInquiryUpdatedAt())) {
            throw new BusinessException(ErrorCode.INQUIRY_CHANGED);
        }

        inquiry.setInquiryStatus(InquiryStatus.ANSWERED);

        CustomerInquiryProcessing processing = processingRepository.save(CustomerInquiryProcessing.builder()
                .processingContent(requestDto.getProcessingContent())
                .customerInquiry(inquiry)
                .mailStatus(InquiryMailStatus.SENDING)
                .mailRequestedAt(mailTime())
                .unread(true)
                .build());
        publishMail(processing);
        return toDto(inquiry, processing).build();
    }

    /** 보낸 답변을 고친다. 문의한 사람에게 새 답변으로 다시 보이고, 메일은 보내지 않는다 (#342) */
    @Transactional
    public CustomerInquiryProcessingResponseDto editAnswer(Long inquiryId, InquiryAnswerEditDto requestDto) {
        CustomerInquiry inquiry = lock(inquiryId);
        if (processingRepository.editAnswer(inquiryId, requestDto.content(), LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)) == 0) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "아직 답변하지 않은 문의입니다.");
        }
        return toDto(inquiry, processingRepository.findByCustomerInquiryInquiryId(inquiryId).orElseThrow()).build();
    }

    private CustomerInquiry lock(Long inquiryId) {
        return customerInquiryRepository.findForUpdate(inquiryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INQUIRY_NOT_FOUND));
    }

    /** 보내지 못한 답변 메일을 다시 보낸다. 두 번 눌러도 상태를 바꾼 요청만 보낸다 (#336) */
    @Transactional
    public CustomerInquiryProcessingResponseDto resendMail(Long inquiryId) {
        LocalDateTime now = mailTime();
        if (processingRepository.restartMail(inquiryId, now, sendingSince(now)) == 0) {
            throw new BusinessException(ErrorCode.INQUIRY_MAIL_NOT_FAILED);
        }
        CustomerInquiryProcessing processing = processingRepository.findByCustomerInquiryInquiryId(inquiryId).orElseThrow();
        publishMail(processing);
        return toDto(processing.getCustomerInquiry(), processing).build();
    }

    private void publishMail(CustomerInquiryProcessing processing) {
        events.publishEvent(new AnswerMail(processing.getCustomerInquiry().getInquiryId(), processing.getMailRequestedAt(),
                processing.getCustomerInquiry().getMember().getMemberId())); // 이메일 주소
    }

    /** 결과를 적을 때 같은 값으로 찾으므로 DB에 남는 자리(마이크로초)까지만 쓴다 */
    private static LocalDateTime mailTime() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }

    private static LocalDateTime sendingSince(LocalDateTime now) {
        return now.minus(SENDING_LIMIT);
    }

    /** 화면에 보일 메일 상태. 기준은 CustomerInquiryProcessingRepository.MAIL_FAILED와 같다 */
    private static InquiryMailStatus mailStatus(CustomerInquiryProcessing processing) {
        boolean stuck = processing.getMailStatus() == InquiryMailStatus.SENDING
                && processing.getMailRequestedAt().isBefore(sendingSince(LocalDateTime.now()));
        return stuck ? InquiryMailStatus.FAILED : processing.getMailStatus();
    }

    private static CustomerInquiryProcessingResponseDto.CustomerInquiryProcessingResponseDtoBuilder toDto(
            CustomerInquiry inquiry, CustomerInquiryProcessing processing) {
        return CustomerInquiryProcessingResponseDto.builder()
                .inquiryId(inquiry.getInquiryId())
                .inquiryTitle(inquiry.getInquiryTitle())
                .inquiryContent(inquiry.getInquiryContent())
                .inquiryCategory(inquiry.getInquiryCategory())
                .inquiryStatus(inquiry.getInquiryStatus().getCode())
                .createdAt(inquiry.getCreatedAt())
                .updatedAt(inquiry.getUpdatedAt())
                .memberEmail(inquiry.getMember() != null ? inquiry.getMember().getMemberId() : "Unknown")
                .answer(processing == null ? null : new InquiryAnswerDto(processing.getProcessingContent(),
                        processing.getFinishTime(), processing.getUpdatedAt(), mailStatus(processing)));
    }
}
