package org.example.stockradar.feature.inquiry.service;

import org.example.stockradar.feature.inquiry.entity.CustomerInquiry;
import org.example.stockradar.feature.inquiry.entity.InquiryStatus;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryRepository;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingRequestDto;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryProcessingRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.feature.inquiry.service.InquiryAnswerMailer.AnswerMail;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

class CustomerInquiryProcessingServiceTest {

    private final CustomerInquiryRepository inquiries = mock(CustomerInquiryRepository.class);
    private final CustomerInquiryProcessingRepository processings = mock(CustomerInquiryProcessingRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final CustomerInquiryProcessingService service = new CustomerInquiryProcessingService(
            inquiries, processings, events);
    private final CustomerInquiryProcessingRequestDto answer = new CustomerInquiryProcessingRequestDto("내용", null);

    private CustomerInquiry inquiry(InquiryStatus status) {
        Member member = new Member("user@test.com", "hashed", "문의자", null, Role.MEMBER);
        CustomerInquiry inquiry = CustomerInquiry.builder().inquiryId(1L).inquiryStatus(status).member(member).build();
        given(inquiries.findForUpdate(1L)).willReturn(Optional.of(inquiry));
        return inquiry;
    }

    @Test
    void 답변하면_처리완료로_바꾸고_문의자에게_보낼_메일을_맡긴다() {
        CustomerInquiry inquiry = inquiry(InquiryStatus.WAITING);
        given(processings.save(any())).willAnswer(call -> call.getArgument(0));

        service.processInquiry(1L, answer);

        assertThat(inquiry.getInquiryStatus()).isEqualTo(InquiryStatus.ANSWERED);
        verify(processings).save(any());
        ArgumentCaptor<AnswerMail> mail = ArgumentCaptor.forClass(AnswerMail.class);
        verify(events).publishEvent(mail.capture());
        assertThat(mail.getValue()).extracting(AnswerMail::email).isEqualTo("user@test.com");
        assertThat(mail.getValue().toString()).isEqualTo("AnswerMail[inquiryId=1]"); // 로그에 주소가 남지 않게
    }

    @Test
    void 이미_답변한_문의는_409() {
        inquiry(InquiryStatus.ANSWERED);

        assertThatThrownBy(() -> service.processInquiry(1L, answer))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INQUIRY_ALREADY_ANSWERED);
        verify(processings, never()).save(any());
        verifyNoInteractions(events);
    }
}
