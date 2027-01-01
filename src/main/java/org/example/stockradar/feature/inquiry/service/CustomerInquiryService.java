package org.example.stockradar.feature.inquiry.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryResponseDto;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryUserRequestDto;
import org.example.stockradar.feature.inquiry.dto.MyInquiryDto;
import org.example.stockradar.feature.inquiry.dto.MyInquiryEditDto;
import org.example.stockradar.feature.inquiry.dto.MyInquirySummaryDto;
import org.example.stockradar.feature.inquiry.entity.CustomerInquiry;
import org.example.stockradar.feature.inquiry.entity.InquiryStatus;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryProcessingRepository;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryRepository;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CustomerInquiryService {
    private final CustomerInquiryRepository repository;
    private final CustomerInquiryProcessingRepository processingRepository;
    private final MemberRepository memberRepository;

    public CustomerInquiryResponseDto saveCustomerInquiry(CustomerInquiryUserRequestDto requestDto, String memberId) {
        // 현재 로그인한 회원 정보 조회
        Member member = memberRepository.findByMemberId(memberId);

        // 회원이 없는 경우 예외 처리
        if (member == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        CustomerInquiry inquiry = CustomerInquiry.builder()
                .inquiryTitle(requestDto.getTitle().strip())
                .inquiryCategory(requestDto.getCategory())
                .inquiryContent(requestDto.getContent())
                .inquiryStatus(InquiryStatus.WAITING)
                .member(member) // 회원 정보 설정
                .build();
        return CustomerInquiryResponseDto.builder()
                .inquiryId(repository.save(inquiry).getInquiryId())
                .build();


    }

    /** 내 문의와 답변. 분류를 주지 않으면 전체 (#342) */
    @Transactional(readOnly = true)
    public Page<MyInquiryDto> getMyInquiries(String memberId, Integer category, Pageable pageable) {
        return repository.findMine(memberId, category, pageable);
    }

    @Transactional(readOnly = true)
    public MyInquirySummaryDto getMySummary(String memberId) {
        List<MyInquirySummaryDto.InquiryCategoryDto> categories = repository.countNewAnswers(memberId);
        return new MyInquirySummaryDto(categories.stream().mapToLong(MyInquirySummaryDto.InquiryCategoryDto::newAnswers).sum(), categories);
    }

    /** 답변을 열어 봤다. 그사이 답변이 고쳐졌으면 고친 답변을 돌려주므로, 보지 못한 답변이 읽은 것으로 남지 않는다 (#342) */
    @Transactional
    public MyInquiryDto readAnswer(Long inquiryId, String memberId) {
        lockMine(inquiryId, memberId);
        processingRepository.markRead(inquiryId);
        return repository.findDto(inquiryId);
    }

    /** 답변이 오기 전에만 고친다. 고친 때를 남겨, 관리자가 고치기 전의 문의에 답하지 않게 한다 (#342) */
    @Transactional
    public MyInquiryDto editInquiry(Long inquiryId, MyInquiryEditDto requestDto, String memberId) {
        CustomerInquiry inquiry = lockWaiting(inquiryId, memberId);
        inquiry.setInquiryTitle(requestDto.title().strip());
        inquiry.setInquiryContent(requestDto.content());
        inquiry.setUpdatedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)); // DB에 남는 자리까지
        repository.flush();
        return repository.findDto(inquiryId);
    }

    /** 답변이 오기 전에만 취소한다. 취소한 문의는 바로 지운다 (#342) */
    @Transactional
    public void cancelInquiry(Long inquiryId, String memberId) {
        repository.delete(lockWaiting(inquiryId, memberId));
    }

    private CustomerInquiry lockWaiting(Long inquiryId, String memberId) {
        CustomerInquiry inquiry = lockMine(inquiryId, memberId);
        if (inquiry.getInquiryStatus() != InquiryStatus.WAITING) {
            throw new BusinessException(ErrorCode.INQUIRY_ALREADY_ANSWERED);
        }
        return inquiry;
    }

    /** 남의 문의는 있는지도 알려 주지 않는다 */
    private CustomerInquiry lockMine(Long inquiryId, String memberId) {
        return repository.findForUpdate(inquiryId)
                .filter(inquiry -> inquiry.getMember() != null && inquiry.getMember().getMemberId().equals(memberId))
                .orElseThrow(() -> new BusinessException(ErrorCode.INQUIRY_NOT_FOUND));
    }
}
