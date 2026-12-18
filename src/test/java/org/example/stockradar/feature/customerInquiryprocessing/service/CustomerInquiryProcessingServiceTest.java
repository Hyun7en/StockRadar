package org.example.stockradar.feature.customerInquiryprocessing.service;

import org.example.stockradar.feature.CustomerInquiry.entity.CustomerInquiry;
import org.example.stockradar.feature.CustomerInquiry.repository.CustomerInquiryRepository;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.customerInquiryprocessing.dto.CustomerInquiryProcessingRequestDto;
import org.example.stockradar.feature.customerInquiryprocessing.repository.CustomerInquiryProcessingRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.feature.auth.service.SmtpMailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

class CustomerInquiryProcessingServiceTest {

    private final CustomerInquiryRepository inquiries = mock(CustomerInquiryRepository.class);
    private final CustomerInquiryProcessingRepository processings = mock(CustomerInquiryProcessingRepository.class);
    private final SmtpMailService mail = mock(SmtpMailService.class);
    private final CustomerInquiryProcessingService service = new CustomerInquiryProcessingService(inquiries);
    private final CustomerInquiryProcessingRequestDto answer = new CustomerInquiryProcessingRequestDto("답변", "내용");

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "mailService", mail);
        ReflectionTestUtils.setField(service, "processingRepository", processings);
        ReflectionTestUtils.setField(service, "transactionTemplate", new TransactionTemplate(mock(PlatformTransactionManager.class)));
    }

    private CustomerInquiry inquiry(int status) {
        Member member = new Member("user@test.com", "hashed", "문의자", null, Role.MEMBER);
        CustomerInquiry inquiry = CustomerInquiry.builder().inquiryId(1L).inquiryStatus(status).member(member).build();
        given(inquiries.findById(1L)).willReturn(Optional.of(inquiry));
        return inquiry;
    }

    @Test
    void 답변하면_처리완료로_바꾸고_문의자에게_메일() {
        CustomerInquiry inquiry = inquiry(0);

        assertThat(service.processInquiry(1L, answer)).isTrue();
        assertThat(inquiry.getInquiryStatus()).isEqualTo(1);
        verify(processings).save(any());
        verify(mail).sendMail("user@test.com", "답변", "내용");
    }

    @Test
    void 이미_답변한_문의는_409() {
        inquiry(1);

        assertThatThrownBy(() -> service.processInquiry(1L, answer))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INQUIRY_ALREADY_ANSWERED);
        verify(processings, never()).save(any());
        verifyNoInteractions(mail);
    }
}
