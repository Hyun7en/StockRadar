package org.example.stockradar.feature.inquiry.service;

import org.example.stockradar.feature.inquiry.entity.CustomerInquiry;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryRepository;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.SmtpMailService;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingRequestDto;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryProcessingRepository;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.willThrow;

/**
 * 답변 메일이 실패해도 답변은 남아야 한다 (#110). 롤백 여부를 보려고 실제 MySQL에서 서비스 트랜잭션을 커밋시킨다.
 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(CustomerInquiryProcessingService.class)
class InquiryAnswerMailFailureTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @MockitoBean SmtpMailService mailService;

    @Autowired CustomerInquiryProcessingService service;
    @Autowired CustomerInquiryRepository inquiryRepository;
    @Autowired CustomerInquiryProcessingRepository processingRepository;
    @Autowired MemberRepository memberRepository;

    @Test
    void 메일이_실패해도_답변은_저장되고_실패를_알린다() {
        Member member = memberRepository.save(new Member(UUID.randomUUID() + "@test.com", "pw", UUID.randomUUID().toString().substring(0, 12), null, Role.MEMBER));
        Long inquiryId = inquiryRepository.save(CustomerInquiry.builder()
                .inquiryCategory(1).inquiryTitle("문의").inquiryContent("내용").inquiryStatus(0).member(member)
                .build()).getInquiryId();
        willThrow(new MailSendException("smtp down")).given(mailService).sendMail(anyString(), anyString(), anyString());

        boolean mailSent = service.processInquiry(inquiryId, new CustomerInquiryProcessingRequestDto("답변", "답변 내용"));

        assertThat(mailSent).isFalse();
        assertThat(inquiryRepository.findById(inquiryId).orElseThrow().getInquiryStatus()).isEqualTo(1);
        assertThat(processingRepository.findAll())
                .anyMatch(p -> p.getCustomerInquiry().getInquiryId().equals(inquiryId) && p.getProcessingTitle().equals("답변"));
    }

    /** 관리자 문의 목록·상세는 트랜잭션 안에서 문의자(지연 로딩)를 읽어야 한다 (#129: open-in-view를 끄면 트랜잭션 밖 지연 로딩이 터진다) */
    @Test
    void 관리자_문의_목록과_상세는_트랜잭션_밖에서_불러도_문의자를_읽는다() {
        Member member = memberRepository.save(new Member(UUID.randomUUID() + "@test.com", "pw", UUID.randomUUID().toString().substring(0, 12), null, Role.MEMBER));
        Long inquiryId = inquiryRepository.save(CustomerInquiry.builder()
                .inquiryCategory(1).inquiryTitle("문의").inquiryContent("내용").inquiryStatus(0).member(member)
                .build()).getInquiryId();

        var list = service.getInquiryList();
        var detail = service.getInquiryById(inquiryId);

        assertThat(list).anyMatch(dto -> dto.getInquiryId().equals(inquiryId) && dto.getMemberEmail().equals(member.getMemberId()));
        assertThat(detail.getMemberEmail()).isEqualTo(member.getMemberId());
    }

    /** 목록은 문의자를 함께 읽어, 문의마다 회원을 따로 조회하지 않는다 (#141) */
    @Test
    void 미처리_문의_조회는_문의자를_함께_가져온다() {
        Member member = memberRepository.save(new Member(UUID.randomUUID() + "@test.com", "pw", UUID.randomUUID().toString().substring(0, 12), null, Role.MEMBER));
        inquiryRepository.save(CustomerInquiry.builder()
                .inquiryCategory(1).inquiryTitle("문의").inquiryContent("내용").inquiryStatus(0).member(member)
                .build());

        assertThat(inquiryRepository.findByInquiryStatus(0))
                .isNotEmpty()
                .allMatch(inquiry -> Hibernate.isInitialized(inquiry.getMember()));
    }
}
