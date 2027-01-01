package org.example.stockradar.feature.inquiry.service;

import jakarta.persistence.EntityManagerFactory;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.SmtpMailService;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingRequestDto;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryUserRequestDto;
import org.example.stockradar.feature.inquiry.dto.InquiryAnswerEditDto;
import org.example.stockradar.feature.inquiry.dto.MyInquiryDto;
import org.example.stockradar.feature.inquiry.dto.MyInquiryEditDto;
import org.example.stockradar.feature.inquiry.dto.MyInquirySummaryDto;
import org.example.stockradar.feature.inquiry.dto.MyInquirySummaryDto.InquiryCategoryDto;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** 내 문의 (#342). 답변, 고치기, 취소가 같은 때 와도 하나만 되는지 실제 MySQL에서 커밋해 본다 */
@Testcontainers
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.properties.hibernate.generate_statistics=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({CustomerInquiryService.class, CustomerInquiryProcessingService.class, InquiryAnswerMailer.class})
class MyInquiryTest {

    private static final int ALERT = 1;
    private static final int PRICE = 2;

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @MockitoBean SmtpMailService mailService;

    @Autowired CustomerInquiryService service;
    @Autowired CustomerInquiryProcessingService admin;
    @Autowired MemberRepository memberRepository;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;

    private String me;

    @BeforeEach
    void setUp() {
        me = member();
    }

    private String member() {
        return memberRepository.save(new Member(UUID.randomUUID() + "@test.com", "pw", UUID.randomUUID().toString().substring(0, 12), null, Role.MEMBER)).getMemberId();
    }

    private Long ask(String memberId, int category) {
        return service.saveCustomerInquiry(new CustomerInquiryUserRequestDto("문의", category, "내용"), memberId).getInquiryId();
    }

    private void answer(Long inquiryId) {
        admin.processInquiry(inquiryId, new CustomerInquiryProcessingRequestDto("답변", null));
    }

    private Long answered() {
        Long inquiryId = ask(me, ALERT);
        answer(inquiryId);
        return inquiryId;
    }

    /** 답변 메일의 결과는 다른 스레드가 늦게 적는다. 앞 테스트의 것까지 모두 적을 때까지 기다린다 (#403) */
    private void awaitMailResults() {
        long until = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (sendingMails() > 0 && System.nanoTime() < until) {
            Thread.onSpinWait();
        }
        assertThat(sendingMails()).isZero();
    }

    private int sendingMails() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM inquiry_processing WHERE mail_status = 'SENDING'", Integer.class);
    }

    private MyInquiryDto mine(Long inquiryId) {
        return service.getMyInquiries(me, null, PageRequest.of(0, 10)).getContent().stream()
                .filter(inquiry -> inquiry.inquiryId().equals(inquiryId)).findFirst().orElse(null);
    }

    private static void assertRefused(ErrorCode expected, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class).extracting("errorCode").isEqualTo(expected);
    }

    @Test
    void 답변이_오면_새_답변으로_보이고_열어_보면_꺼진다() {
        Long inquiryId = ask(me, ALERT);
        assertThat(mine(inquiryId).answer()).isNull();
        assertThat(mine(inquiryId).newAnswer()).isFalse();

        answer(inquiryId);

        assertThat(mine(inquiryId).answer().content()).isEqualTo("답변");
        assertThat(mine(inquiryId).answer().answeredAt()).isNotNull();
        assertThat(mine(inquiryId).answer().updatedAt()).isNull();
        assertThat(mine(inquiryId).newAnswer()).isTrue();
        MyInquiryDto read = service.readAnswer(inquiryId, me);
        assertThat(read.answer().content()).isEqualTo("답변");
        assertThat(read.newAnswer()).isFalse();
        assertThat(mine(inquiryId).newAnswer()).isFalse();
    }

    @Test
    void 답변을_고치면_고친_시각과_함께_다시_새_답변이_된다() {
        Long inquiryId = answered();
        service.readAnswer(inquiryId, me);

        admin.editAnswer(inquiryId, new InquiryAnswerEditDto("고친 답변"));

        assertThat(mine(inquiryId).answer().content()).isEqualTo("고친 답변");
        assertThat(mine(inquiryId).answer().updatedAt()).isNotNull();
        assertThat(mine(inquiryId).newAnswer()).isTrue();
        assertRefused(ErrorCode.RESOURCE_NOT_FOUND, () -> admin.editAnswer(ask(me, ALERT), new InquiryAnswerEditDto("답변")));
        assertRefused(ErrorCode.INQUIRY_NOT_FOUND, () -> admin.editAnswer(-1L, new InquiryAnswerEditDto("답변")));
    }

    @Test
    void 남의_문의는_보이지_않고_읽음_고치기_취소는_없는_문의처럼_404() {
        String other = member();
        Long waiting = ask(other, PRICE);
        Long answered = ask(other, PRICE);
        answer(answered);

        assertThat(service.getMyInquiries(me, null, PageRequest.of(0, 10))).isEmpty();
        assertThat(service.getMySummary(me)).isEqualTo(new MyInquirySummaryDto(0, List.of()));
        for (Long inquiryId : List.of(waiting, answered, -1L)) {
            assertRefused(ErrorCode.INQUIRY_NOT_FOUND, () -> service.readAnswer(inquiryId, me));
            assertRefused(ErrorCode.INQUIRY_NOT_FOUND, () -> service.editInquiry(inquiryId, new MyInquiryEditDto("남이", "고침"), me));
            assertRefused(ErrorCode.INQUIRY_NOT_FOUND, () -> service.cancelInquiry(inquiryId, me));
        }
        assertThat(service.getMyInquiries(other, null, PageRequest.of(0, 10)).getContent())
                .extracting(MyInquiryDto::title, MyInquiryDto::newAnswer)
                .containsExactly(tuple("문의", true), tuple("문의", false));
    }

    @Test
    void 답변이_오기_전에는_고치고_취소하고_온_뒤에는_409() {
        Long inquiryId = ask(me, ALERT);

        MyInquiryDto edited = service.editInquiry(inquiryId, new MyInquiryEditDto(" 고친 제목 ", "고친 내용"), me);

        assertThat(edited.title()).isEqualTo("고친 제목");
        assertThat(edited.content()).isEqualTo("고친 내용");
        assertThat(mine(inquiryId)).isEqualTo(edited);
        service.cancelInquiry(inquiryId, me);
        assertThat(mine(inquiryId)).isNull();
        assertRefused(ErrorCode.INQUIRY_NOT_FOUND, () -> answer(inquiryId)); // 취소한 문의에는 답변할 수 없다

        Long answered = answered();
        assertRefused(ErrorCode.INQUIRY_ALREADY_ANSWERED, () -> service.editInquiry(answered, new MyInquiryEditDto("제목", "내용"), me));
        assertRefused(ErrorCode.INQUIRY_ALREADY_ANSWERED, () -> service.cancelInquiry(answered, me));
    }

    @Test
    void 고치기_전의_문의를_보고_쓴_답변은_409이고_다시_보면_답할_수_있다() {
        Long inquiryId = ask(me, ALERT);
        assertThat(admin.getInquiryById(inquiryId).getUpdatedAt()).isNull();
        service.editInquiry(inquiryId, new MyInquiryEditDto("제목", "고친 내용"), me);

        assertRefused(ErrorCode.INQUIRY_CHANGED, () -> answer(inquiryId));

        assertThat(mine(inquiryId).answer()).isNull();
        admin.processInquiry(inquiryId, new CustomerInquiryProcessingRequestDto("답변", admin.getInquiryById(inquiryId).getUpdatedAt()));
        assertThat(mine(inquiryId).answer().content()).isEqualTo("답변");
    }

    @Test
    void 분류마다_모아_보고_새_답변을_세며_문의가_늘어도_쿼리_수는_같다() {
        List<Long> alerts = Stream.generate(() -> ask(me, ALERT)).limit(11).toList();
        Long price = ask(me, PRICE);
        answer(alerts.get(0));
        answer(alerts.get(1));
        answer(price);
        service.readAnswer(price, me);
        awaitMailResults(); // 쿼리 수는 모든 스레드의 것을 센다
        Statistics statistics = emf.unwrap(SessionFactory.class).getStatistics();

        long start = statistics.getPrepareStatementCount();
        var all = service.getMyInquiries(me, null, PageRequest.of(0, 10));
        assertThat(statistics.getPrepareStatementCount() - start).isEqualTo(2); // 목록과 개수
        MyInquirySummaryDto summary = service.getMySummary(me);
        assertThat(statistics.getPrepareStatementCount() - start).isEqualTo(3);

        assertThat(all.getTotalElements()).isEqualTo(12);
        assertThat(all.getContent()).first().extracting(MyInquiryDto::inquiryId).isEqualTo(price); // 최근에 문의한 것부터
        assertThat(service.getMyInquiries(me, ALERT, PageRequest.of(1, 10)).getContent()).extracting(MyInquiryDto::inquiryId).containsExactly(alerts.get(0));
        assertThat(service.getMyInquiries(me, 5, PageRequest.of(0, 10))).isEmpty();
        assertThat(summary).isEqualTo(new MyInquirySummaryDto(2, List.of(new InquiryCategoryDto(ALERT, 2L), new InquiryCategoryDto(PRICE, 0L))));
    }

    /** 먼저 온 쪽이 끝나기 전에 온 요청이 기다렸다가, 바뀐 문의를 보고 답하는지 본다. 먼저 온 쪽은 잠근 채 커밋을 미룬다 */
    private ErrorCode after(Runnable first, Runnable second) throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(status -> {
            first.run();
            locked.countDown();
            await(commit);
        }));
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<ErrorCode> waiter = CompletableFuture.supplyAsync(() -> {
            try {
                second.run();
                return null;
            } catch (BusinessException e) {
                return e.getErrorCode();
            }
        });
        Thread.sleep(300);
        assertThat(waiter).isNotDone(); // 잠금을 기다린다
        commit.countDown();
        holder.get(10, TimeUnit.SECONDS);
        return waiter.get(10, TimeUnit.SECONDS);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void 관리자_둘이_같은_때_답변하면_늦은_쪽은_409() throws Exception {
        Long inquiryId = ask(me, ALERT);

        assertThat(after(() -> answer(inquiryId), () -> answer(inquiryId))).isEqualTo(ErrorCode.INQUIRY_ALREADY_ANSWERED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inquiry_processing WHERE inquiry_id = ?", Integer.class, inquiryId)).isOne();
    }

    @Test
    void 답변과_취소가_겹치면_먼저_온_쪽만_된다() throws Exception {
        Long answeredFirst = ask(me, ALERT);
        Long cancelledFirst = ask(me, ALERT);

        assertThat(after(() -> answer(answeredFirst), () -> service.cancelInquiry(answeredFirst, me))).isEqualTo(ErrorCode.INQUIRY_ALREADY_ANSWERED);
        assertThat(after(() -> service.cancelInquiry(cancelledFirst, me), () -> answer(cancelledFirst))).isEqualTo(ErrorCode.INQUIRY_NOT_FOUND);

        assertThat(mine(answeredFirst).answer()).isNotNull();
        assertThat(mine(cancelledFirst)).isNull();
    }

    @Test
    void 답변과_고치기가_겹치면_먼저_온_쪽만_된다() throws Exception {
        Long answeredFirst = ask(me, ALERT);
        Long editedFirst = ask(me, ALERT);
        MyInquiryEditDto edit = new MyInquiryEditDto("제목", "고친 내용");

        assertThat(after(() -> answer(answeredFirst), () -> service.editInquiry(answeredFirst, edit, me))).isEqualTo(ErrorCode.INQUIRY_ALREADY_ANSWERED);
        assertThat(after(() -> service.editInquiry(editedFirst, edit, me), () -> answer(editedFirst))).isEqualTo(ErrorCode.INQUIRY_CHANGED);

        assertThat(mine(answeredFirst).content()).isEqualTo("내용");
        assertThat(mine(editedFirst).content()).isEqualTo("고친 내용");
        assertThat(mine(editedFirst).answer()).isNull();
    }

    @Test
    void 읽는_것과_답변_고치기가_겹쳐도_보지_못한_답변은_새_답변으로_남는다() throws Exception {
        Long readFirst = answered();
        Long editedFirst = answered();
        InquiryAnswerEditDto edit = new InquiryAnswerEditDto("고친 답변");

        assertThat(after(() -> service.readAnswer(readFirst, me), () -> admin.editAnswer(readFirst, edit))).isNull();
        assertThat(mine(readFirst).newAnswer()).isTrue();

        MyInquiryDto[] seen = new MyInquiryDto[1];
        assertThat(after(() -> admin.editAnswer(editedFirst, edit), () -> seen[0] = service.readAnswer(editedFirst, me))).isNull();
        assertThat(seen[0].answer().content()).isEqualTo("고친 답변"); // 꺼졌다면 고친 답변을 본 것이다
        assertThat(mine(editedFirst).newAnswer()).isFalse();
    }
}
