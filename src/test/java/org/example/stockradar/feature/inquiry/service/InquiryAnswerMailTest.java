package org.example.stockradar.feature.inquiry.service;

import jakarta.persistence.EntityManagerFactory;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.SmtpMailService;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingRequestDto;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingResponseDto;
import org.example.stockradar.feature.inquiry.dto.InquiryAnswerEditDto;
import org.example.stockradar.feature.inquiry.dto.InquiryCountsDto;
import org.example.stockradar.feature.inquiry.entity.CustomerInquiry;
import org.example.stockradar.feature.inquiry.entity.InquiryMailStatus;
import org.example.stockradar.feature.inquiry.entity.InquiryStatus;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryProcessingRepository;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/** 문의 답변과 메일 (#110, #336). 커밋 뒤의 메일과 결과까지 보도록 실제 MySQL에서 커밋한다. */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.properties.hibernate.generate_statistics=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({CustomerInquiryProcessingService.class, InquiryAnswerMailer.class})
class InquiryAnswerMailTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @MockitoBean SmtpMailService mailService;

    @Autowired CustomerInquiryProcessingService service;
    @Autowired CustomerInquiryRepository inquiryRepository;
    @Autowired CustomerInquiryProcessingRepository processingRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;

    private Member member;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM inquiry_processing"); // 개수와 목록은 전체를 세므로 앞 테스트의 문의를 비운다
        jdbc.update("DELETE FROM customer_inquiry");
        member = member();
    }

    private Member member() {
        return memberRepository.save(new Member(UUID.randomUUID() + "@test.com", "pw", UUID.randomUUID().toString().substring(0, 12), null, Role.MEMBER));
    }

    private Long ask(Member by) {
        return inquiryRepository.save(CustomerInquiry.builder()
                .inquiryCategory(1).inquiryTitle("문의").inquiryContent("내용").inquiryStatus(InquiryStatus.WAITING).member(by)
                .build()).getInquiryId();
    }

    private CustomerInquiryProcessingResponseDto answer(Long inquiryId) {
        return service.processInquiry(inquiryId, new CustomerInquiryProcessingRequestDto("답변 내용", null));
    }

    private Long answered() {
        Long inquiryId = ask(member);
        answer(inquiryId);
        return inquiryId;
    }

    /** 답변한 문의를 메일 상태가 정해진 채로 둔다 */
    private Long answeredWith(InquiryMailStatus status, int minutesAgo) {
        Long inquiryId = answered();
        awaitStatus(inquiryId, InquiryMailStatus.SENT);
        jdbc.update("UPDATE inquiry_processing SET mail_status = ?, mail_requested_at = ? WHERE inquiry_id = ?",
                status == null ? null : status.name(), LocalDateTime.now().minusMinutes(minutesAgo), inquiryId);
        return inquiryId;
    }

    private InquiryMailStatus shown(Long inquiryId) {
        return service.getInquiryById(inquiryId).getAnswer().mailStatus();
    }

    private void awaitStatus(Long inquiryId, InquiryMailStatus expected) {
        long until = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (shown(inquiryId) != expected && System.nanoTime() < until) {
            Thread.onSpinWait();
        }
        assertThat(shown(inquiryId)).isEqualTo(expected);
    }

    private void smtpDown() {
        willThrow(new MailSendException("550 5.1.1 <" + member.getMemberId() + "> rejected")).given(mailService).sendMail(anyString(), anyString(), anyString());
    }

    @Test
    void 메일이_오래_걸려도_답변은_기다리지_않고_결과는_나중에_남는다() {
        CountDownLatch smtp = new CountDownLatch(1);
        willAnswer(call -> smtp.await(20, TimeUnit.SECONDS)).given(mailService).sendMail(anyString(), anyString(), anyString());
        Long inquiryId = ask(member);

        var saved = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> answer(inquiryId));

        assertThat(saved.getInquiryStatus()).isEqualTo(1);
        assertThat(saved.getAnswer().content()).isEqualTo("답변 내용");
        assertThat(saved.getAnswer().answeredAt()).isNotNull();
        assertThat(saved.getAnswer().mailStatus()).isEqualTo(InquiryMailStatus.SENDING);
        assertThat(shown(inquiryId)).isEqualTo(InquiryMailStatus.SENDING);
        smtp.countDown();
        awaitStatus(inquiryId, InquiryMailStatus.SENT);
        // 답변이 왔다고만 알리고 내 문의로 안내한다. 문의와 답변은 메일에 넣지 않는다 (#342)
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendMail(eq(member.getMemberId()), eq("[StockRadar] 문의에 답변이 등록되었습니다"), text.capture());
        assertThat(text.getValue()).contains("http://localhost:5173/profile/inquiries").doesNotContain("답변 내용");
    }

    /** 상태는 enum이지만 DB에는 전처럼 숫자로 남는다 (#405) */
    @Test
    void 문의_상태는_DB에_기다림_0_답변함_1로_남는다() {
        Long inquiryId = ask(member);
        assertThat(storedStatus(inquiryId)).isEqualTo(0);

        answer(inquiryId);

        assertThat(storedStatus(inquiryId)).isEqualTo(1);
    }

    private Integer storedStatus(Long inquiryId) {
        return jdbc.queryForObject("SELECT inquiry_status FROM customer_inquiry WHERE inquiry_id = ?", Integer.class, inquiryId);
    }

    @Test
    void 메일이_실패해도_답변은_남고_못_보냈다고_적으며_주소를_로그에_남기지_않는다(CapturedOutput output) {
        smtpDown();

        Long inquiryId = answered();

        awaitStatus(inquiryId, InquiryMailStatus.FAILED);
        var inquiry = service.getInquiryById(inquiryId);
        assertThat(inquiry.getInquiryStatus()).isEqualTo(1);
        assertThat(inquiry.getAnswer().content()).isEqualTo("답변 내용");
        assertThat(service.getCounts()).isEqualTo(new InquiryCountsDto(0, 1));
        assertThat(output.getAll()).contains("문의 " + inquiryId + " 답변 메일 발송 실패").doesNotContain(member.getMemberId());
    }

    @Test
    void 답변이_커밋되지_않으면_메일을_보내지_않는다() {
        Long inquiryId = ask(member);

        transactionTemplate.executeWithoutResult(status -> {
            answer(inquiryId);
            status.setRollbackOnly();
        });

        verify(mailService, after(500).never()).sendMail(anyString(), anyString(), anyString());
        assertThat(service.getInquiryById(inquiryId).getInquiryStatus()).isZero();
        assertThat(service.getInquiryById(inquiryId).getAnswer()).isNull();
    }

    @Test
    void 오래_보내는_중이면_못_보낸_것으로_보고_전에_보낸_답변은_세지_않는다() {
        Long stuck = answeredWith(InquiryMailStatus.SENDING, 6);
        Long sending = answeredWith(InquiryMailStatus.SENDING, 4);
        Long failed = answeredWith(InquiryMailStatus.FAILED, 0);
        Long old = answeredWith(null, 0);
        ask(member);

        assertThat(shown(stuck)).isEqualTo(InquiryMailStatus.FAILED);
        assertThat(shown(sending)).isEqualTo(InquiryMailStatus.SENDING);
        assertThat(shown(failed)).isEqualTo(InquiryMailStatus.FAILED);
        assertThat(shown(old)).isNull();
        assertThat(service.getCounts()).isEqualTo(new InquiryCountsDto(1, 2));
    }

    @Test
    void 메일을_보내는_사이_탈퇴해_답변이_없어져도_오류가_없다(CapturedOutput output) throws Exception {
        CountDownLatch sending = new CountDownLatch(1);
        CountDownLatch withdrawn = new CountDownLatch(1);
        willAnswer(call -> {
            sending.countDown();
            return withdrawn.await(10, TimeUnit.SECONDS);
        }).given(mailService).sendMail(anyString(), anyString(), anyString());
        answered();
        assertThat(sending.await(5, TimeUnit.SECONDS)).isTrue();

        transactionTemplate.executeWithoutResult(status -> { // MemberWithdrawalService와 같은 순서
            processingRepository.deleteByMemberCode(member.getMemberCode());
            inquiryRepository.deleteByMemberCode(member.getMemberCode());
        });
        Statistics statistics = statistics();
        long before = statistics.getPrepareStatementCount();
        withdrawn.countDown();

        long until = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (statistics.getPrepareStatementCount() == before && System.nanoTime() < until) {
            Thread.onSpinWait();
        }
        assertThat(statistics.getPrepareStatementCount()).isGreaterThan(before); // 결과를 적으려고 했다
        verify(mailService, after(300).times(1)).sendMail(anyString(), anyString(), anyString());
        assertThat(processingRepository.count()).isZero();
        assertThat(output.getAll()).doesNotContain("Unexpected exception");
    }

    @Test
    void 못_보낸_메일을_다시_보내면_표시와_개수가_사라지고_답변은_그대로다() {
        for (Long inquiryId : List.of(answeredWith(InquiryMailStatus.FAILED, 0), answeredWith(InquiryMailStatus.SENDING, 6))) {
            var before = service.getInquiryById(inquiryId).getAnswer();

            var resent = service.resendMail(inquiryId).getAnswer();

            assertThat(resent.mailStatus()).isEqualTo(InquiryMailStatus.SENDING); // 답변한 때가 아니라 다시 보내기 시작한 때로 잰다
            assertThat(resent.answeredAt()).isEqualTo(before.answeredAt());
            awaitStatus(inquiryId, InquiryMailStatus.SENT);
            assertThat(service.getInquiryById(inquiryId).getAnswer()).usingRecursiveComparison().ignoringFields("mailStatus").isEqualTo(before);
        }
        assertThat(service.getCounts().mailFailed()).isZero();
        verify(mailService, timeout(3000).times(4)).sendMail(eq(member.getMemberId()), anyString(), anyString()); // 문의마다 처음과 다시
    }

    @Test
    void 다시_보내도_실패하면_다시_못_보냄이다() {
        Long inquiryId = answeredWith(InquiryMailStatus.FAILED, 0);
        smtpDown();

        service.resendMail(inquiryId);

        awaitStatus(inquiryId, InquiryMailStatus.FAILED);
        assertThat(service.getCounts().mailFailed()).isOne();
    }

    @Test
    void 답변을_고쳐도_메일을_보내지_않고_메일_상태도_그대로다() {
        Long inquiryId = answeredWith(InquiryMailStatus.FAILED, 0);
        clearInvocations(mailService);

        var edited = service.editAnswer(inquiryId, new InquiryAnswerEditDto("고친 답변")).getAnswer();

        assertThat(edited.content()).isEqualTo("고친 답변");
        assertThat(edited.updatedAt()).isNotNull();
        assertThat(edited.mailStatus()).isEqualTo(InquiryMailStatus.FAILED);
        verify(mailService, after(300).never()).sendMail(anyString(), anyString(), anyString());
    }

    @Test
    void 메일을_보내는_사이_답변을_고쳐도_메일_결과가_남는다() {
        CountDownLatch smtp = new CountDownLatch(1);
        willAnswer(call -> smtp.await(10, TimeUnit.SECONDS)).given(mailService).sendMail(anyString(), anyString(), anyString());
        Long inquiryId = answered();

        service.editAnswer(inquiryId, new InquiryAnswerEditDto("고친 답변"));
        smtp.countDown();

        awaitStatus(inquiryId, InquiryMailStatus.SENT);
        assertThat(service.getInquiryById(inquiryId).getAnswer().content()).isEqualTo("고친 답변");
    }

    @Test
    void 못_보낸_메일이_아니면_다시_보내지_않는다() {
        List<Long> refused = List.of(answeredWith(InquiryMailStatus.SENT, 10), answeredWith(InquiryMailStatus.SENDING, 0), answeredWith(null, 0), ask(member), -1L);
        clearInvocations(mailService);

        for (Long inquiryId : refused) {
            assertThatThrownBy(() -> service.resendMail(inquiryId))
                    .isInstanceOf(BusinessException.class).extracting("errorCode").isEqualTo(ErrorCode.INQUIRY_MAIL_NOT_FAILED);
        }
        verify(mailService, after(300).never()).sendMail(anyString(), anyString(), anyString());
    }

    @Test
    void 동시에_여러_번_눌러도_한_통만_보낸다() {
        Long inquiryId = answeredWith(InquiryMailStatus.FAILED, 0);
        clearInvocations(mailService);
        CountDownLatch smtp = new CountDownLatch(1);
        willAnswer(call -> smtp.await(10, TimeUnit.SECONDS)).given(mailService).sendMail(anyString(), anyString(), anyString());

        List<CompletableFuture<Boolean>> clicks = IntStream.range(0, 6).mapToObj(i -> CompletableFuture.supplyAsync(() -> {
            try {
                service.resendMail(inquiryId);
                return true;
            } catch (BusinessException e) {
                return false;
            }
        })).toList();

        assertThat(clicks.stream().map(CompletableFuture::join).filter(sent -> sent)).hasSize(1);
        smtp.countDown();
        verify(mailService, after(300).times(1)).sendMail(anyString(), anyString(), anyString());
    }

    @Test
    void 먼저_보낸_메일이_늦게_끝나도_다시_보낸_메일의_상태를_덮지_않는다() throws Exception {
        CountDownLatch first = new CountDownLatch(1);
        CountDownLatch second = new CountDownLatch(1);
        List<CountDownLatch> latches = List.of(first, second);
        var calls = new AtomicInteger();
        var failedOnce = new CountDownLatch(1);
        willAnswer(call -> {
            int n = calls.getAndIncrement();
            latches.get(n).await(10, TimeUnit.SECONDS);
            if (n == 0) {
                failedOnce.countDown();
                throw new MailSendException("늦은 실패");
            }
            return null;
        }).given(mailService).sendMail(anyString(), anyString(), anyString());
        Long inquiryId = answered();
        verify(mailService, timeout(3000)).sendMail(anyString(), anyString(), anyString());
        jdbc.update("UPDATE inquiry_processing SET mail_requested_at = mail_requested_at - INTERVAL 6 MINUTE WHERE inquiry_id = ?", inquiryId);
        service.resendMail(inquiryId);
        verify(mailService, timeout(3000).times(2)).sendMail(anyString(), anyString(), anyString());

        first.countDown();
        assertThat(failedOnce.await(5, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(300); // 늦은 결과를 적을 시간을 준다
        assertThat(shown(inquiryId)).isEqualTo(InquiryMailStatus.SENDING);

        second.countDown();
        awaitStatus(inquiryId, InquiryMailStatus.SENT);
    }

    @Test
    void 처리한_문의는_최근에_답변한_것부터_10개씩이고_쿼리_수가_늘지_않는다() {
        List<Long> ids = Stream.generate(() -> ask(member())).limit(12).peek(this::answer).toList();
        ids.forEach(id -> awaitStatus(id, InquiryMailStatus.SENT));
        for (int i = 0; i < 12; i++) { // 나중에 물은 문의일수록 먼저 답변했다. 마지막 둘은 같은 때
            jdbc.update("UPDATE inquiry_processing SET finish_time = '2026-12-01 10:00:00' - INTERVAL ? HOUR WHERE inquiry_id = ?", Math.min(i, 10), ids.get(i));
        }
        ask(member);
        Statistics statistics = statistics();

        long start = statistics.getPrepareStatementCount();
        Page<CustomerInquiryProcessingResponseDto> first = service.getAnsweredInquiries(PageRequest.of(0, 10));
        assertThat(statistics.getPrepareStatementCount() - start).isEqualTo(2); // 목록과 개수
        assertThat(first.getTotalElements()).isEqualTo(12);
        assertThat(first.getContent()).extracting(CustomerInquiryProcessingResponseDto::getInquiryId).containsExactlyElementsOf(ids.subList(0, 10));
        assertThat(first.getContent().get(0).getAnswer().content()).isEqualTo("답변 내용");
        assertThat(first.getContent()).extracting(CustomerInquiryProcessingResponseDto::getMemberEmail).doesNotHaveDuplicates().doesNotContain("Unknown");
        assertThat(service.getAnsweredInquiries(PageRequest.of(1, 10)).getContent())
                .extracting(CustomerInquiryProcessingResponseDto::getInquiryId).containsExactly(ids.get(11), ids.get(10));
    }

    private Statistics statistics() {
        return emf.unwrap(SessionFactory.class).getStatistics();
    }

    /** 관리자 문의 목록·상세는 트랜잭션 안에서 문의자(지연 로딩)를 읽어야 한다 (#129: open-in-view를 끄면 트랜잭션 밖 지연 로딩이 터진다) */
    @Test
    void 관리자_문의_목록과_상세는_트랜잭션_밖에서_불러도_문의자를_읽는다() {
        Long inquiryId = ask(member);

        var list = service.getInquiryList();
        var detail = service.getInquiryById(inquiryId);

        assertThat(list).anyMatch(dto -> dto.getInquiryId().equals(inquiryId) && dto.getMemberEmail().equals(member.getMemberId()));
        assertThat(detail.getMemberEmail()).isEqualTo(member.getMemberId());
    }

    /** 목록은 문의자를 함께 읽어, 문의마다 회원을 따로 조회하지 않는다 (#141) */
    @Test
    void 미처리_문의_조회는_문의자를_함께_가져온다() {
        ask(member);

        assertThat(inquiryRepository.findByInquiryStatus(InquiryStatus.WAITING))
                .isNotEmpty()
                .allMatch(inquiry -> Hibernate.isInitialized(inquiry.getMember()));
    }
}
