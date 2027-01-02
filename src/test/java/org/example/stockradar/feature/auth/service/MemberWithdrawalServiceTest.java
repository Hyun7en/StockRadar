package org.example.stockradar.feature.auth.service;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.exceptions.HierarchyException;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.dto.CommentResponseDto;
import org.example.stockradar.feature.board.image.BoardImageLinker;
import org.example.stockradar.feature.board.service.BoardLikeService;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.feature.board.service.BoardWriteGuard;
import org.example.stockradar.feature.board.service.ReportCloser;
import org.example.stockradar.feature.inquiry.dto.CustomerInquiryProcessingRequestDto;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryRepository;
import org.example.stockradar.feature.inquiry.service.CustomerInquiryProcessingService;
import org.example.stockradar.feature.inquiry.service.InquiryAnswerMailer;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.AdditionalMatchers.and;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** 탈퇴하면 개인 데이터는 지워지고 글은 남는다 (#167). 외래 키까지 걸리도록 실제 MySQL에서 커밋한다 */
@Testcontainers
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "discord.server-id=100"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@ExtendWith(OutputCaptureExtension.class)
@Import({MemberWithdrawalService.class, WithdrawalMailer.class, DiscordServerLeaver.class, CustomerInquiryProcessingService.class, InquiryAnswerMailer.class, WithdrawnAccountService.class, MemberService.class, NicknameService.class, BoardService.class, BoardLikeService.class, BoardImageLinker.class, ReportCloser.class, CommentService.class, BoardWriteGuard.class})
class MemberWithdrawalServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    /** 회원 번호로 개인 데이터를 저장하는 테이블 → 회원 컬럼 */
    private static final Map<String, String> PERSONAL = Map.of(
            "member", "member_code", "interest_products", "member_code", "notification_settings", "member_code",
            "notification_log", "member_code", "customer_inquiry", "member_id");

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean PhoneVerificationService phoneVerificationService;
    @MockitoBean EmailVerificationService emailVerificationService;
    @MockitoBean LoginSessionService sessions;
    @MockitoBean WithdrawalIdentityService identityService;
    @MockitoBean SmtpMailService mail;
    @MockitoBean(answers = Answers.RETURNS_DEEP_STUBS) JDA jda;
    @MockitoSpyBean CustomerInquiryRepository inquiryRepository;
    @MockitoBean RedisRateLimiter rateLimiter;

    @Autowired MemberWithdrawalService withdrawalService;
    @Autowired MemberRepository memberRepository;
    @Autowired BoardService boardService;
    @Autowired BoardLikeService boardLikeService;
    @Autowired CommentService commentService;
    @Autowired CustomerInquiryProcessingService inquiryProcessingService;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;

    private Member me;
    private Member other;
    private Long myBoard;
    private Long otherBoard;

    @BeforeEach
    void setUp() {
        me = member("hashed");
        other = member("hashed");
        myBoard = boardService.saveBoard(new BoardRequestDto("내 글", "내용"), me.getMemberId()).getBoardId();
        otherBoard = boardService.saveBoard(new BoardRequestDto("남의 글", "내용"), other.getMemberId()).getBoardId();
        comment(otherBoard, "내 댓글", me);
        comment(myBoard, "남의 댓글", other);
        personalData(me);
        personalData(other);
        given(passwordEncoder.matches("my-pw", "hashed")).willReturn(true);
    }

    private Member member(String password) {
        String id = UUID.randomUUID().toString();
        return memberRepository.save(new Member(id + "@test.com", password, id.substring(0, 12), "01012345678", Role.MEMBER));
    }

    private void comment(Long boardId, String content, Member author) {
        commentService.insertComment(boardId, CommentRequestDto.builder().content(content).build(), author.getMemberId());
    }

    /** 관심 제품, 알림 설정·발송 기록, 답변까지 달린 문의를 하나씩 만든다 */
    private void personalData(Member member) {
        Long code = member.getMemberCode();
        jdbc.update("INSERT IGNORE INTO store (store_id, store_name) VALUES (1, '판매처')");
        jdbc.update("INSERT IGNORE INTO product (product_id, product_name, model_name) VALUES (1, '제품', 'model')");
        jdbc.update("INSERT IGNORE INTO product_store (product_store_id, product_id, store_id, product_url, availability, last_updated) VALUES (1, 1, 1, 'https://example.com/1', 1, NOW(6))");
        jdbc.update("INSERT INTO interest_products (member_code, product_store_id) VALUES (?, 1)", code);
        jdbc.update("INSERT INTO notification_outbox (event_id, interest_product_id, type, availability, created_at) SELECT UUID(), id, 'STOCK_CHANGE', 1, NOW(6) FROM interest_products WHERE member_code = ?", code);
        jdbc.update("INSERT INTO notification_settings (member_code, channel, enabled) VALUES (?, 'EMAIL', 1)", code);
        jdbc.update("INSERT INTO notification_log (member_code, product_store_id, type, channel, status, created_at) VALUES (?, 1, 'STOCK_CHANGE', 'EMAIL', 'SENT', NOW(6))", code);
        jdbc.update("INSERT INTO customer_inquiry (member_id, inquiry_title, inquiry_content, inquiry_category, inquiry_status) VALUES (?, '문의', '내용', 1, 1)", code);
        jdbc.update("INSERT INTO inquiry_processing (inquiry_id, processing_title, processing_content) SELECT inquiry_id, '답변', '내용' FROM customer_inquiry WHERE member_id = ?", code);
    }

    private int rows(String table, Member member) {
        return count("SELECT COUNT(*) FROM " + table + " WHERE " + PERSONAL.get(table) + " = " + member.getMemberCode());
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    @Test
    void 탈퇴하면_내_개인_데이터만_모두_지운다() {
        int answers = count("SELECT COUNT(*) FROM inquiry_processing");
        int pending = count("SELECT COUNT(*) FROM notification_outbox");
        int blocked = count("SELECT COUNT(*) FROM withdrawn_account");

        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);

        assertThat(PERSONAL.keySet()).allSatisfy(table -> {
            assertThat(rows(table, me)).as(table).isZero();
            assertThat(rows(table, other)).as(table).isOne();
        });
        assertThat(count("SELECT COUNT(*) FROM inquiry_processing")).isEqualTo(answers - 1);
        assertThat(count("SELECT COUNT(*) FROM notification_outbox")).isEqualTo(pending - 1);  // 보낼 알림도 (#313)
        assertThat(count("SELECT COUNT(*) FROM withdrawn_account")).isEqualTo(blocked + 1);  // 다시 가입을 막을 값만 남는다 (#367)
        verify(sessions).deleteAllSessions(me.getMemberId());
    }

    @Test
    void 관리자가_탈퇴해도_접속기록은_남는다() {
        Long code = me.getMemberCode();
        jdbc.update("INSERT INTO admin_access_log (member_code, accessed_at, ip, method, path) VALUES (?, NOW(6), '1.2.3.4', 'GET', '/api/v1/admin/reports')", code);

        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);

        assertThat(rows("member", me)).isZero();
        assertThat(count("SELECT COUNT(*) FROM admin_access_log WHERE member_code = " + code)).isOne();
    }

    @Test
    void 글과_댓글은_작성자_없이_남고_다른_회원이_건드릴_수_없다() {
        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);

        assertThat(boardService.findBoard(myBoard).nickname()).isEqualTo("탈퇴한 회원");
        CommentResponseDto mine = commentService.getComments(otherBoard, PageRequest.of(0, 10), other.getMemberId()).getContent().get(0);
        assertThat(mine.content()).isEqualTo("내 댓글");
        assertThat(mine.nickname()).isEqualTo("탈퇴한 회원");
        assertThat(mine.mine()).isFalse();
        // 남의 댓글과 글은 그대로
        assertThat(commentService.getComments(myBoard, PageRequest.of(0, 10), null).getContent())
                .extracting(CommentResponseDto::nickname).containsExactly(other.getNickname());
        assertThat(boardService.findBoard(otherBoard).nickname()).isEqualTo(other.getNickname());

        assertThatThrownBy(() -> boardService.deleteBoard(myBoard, "my-pw", other.getMemberId()))
                .extracting("errorCode").isEqualTo(ErrorCode.NOT_AUTHOR);
    }

    @Test
    void 글에_붙은_사진은_올린_사람만_비우고_남긴다() {
        for (Member member : List.of(me, other)) {
            jdbc.update("INSERT INTO board_image (image_id, member_code, board_id, display_order, width, height, size_bytes, unattached_at) VALUES (?, ?, ?, 0, 1, 1, 1, NOW(6))",
                    UUID.randomUUID().toString(), member.getMemberCode(), member == me ? myBoard : otherBoard);
        }

        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);

        assertThat(boardService.findBoard(myBoard).images()).hasSize(1);
        assertThat(count("SELECT COUNT(*) FROM board_image WHERE member_code IS NULL AND board_id = " + myBoard)).isOne();
        assertThat(count("SELECT COUNT(*) FROM board_image WHERE member_code = " + other.getMemberCode())).isOne();
    }

    @Test
    void 답글도_작성자_없이_남는다() {
        Long parent = commentService.insertComment(otherBoard, CommentRequestDto.builder().content("부모").build(), other.getMemberId());
        commentService.insertComment(otherBoard, CommentRequestDto.builder().parentId(parent).content("내 답글").build(), me.getMemberId());

        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);

        CommentResponseDto reply = commentService.getComments(otherBoard, PageRequest.of(0, 10), null).getContent().get(1).replies().get(0);
        assertThat(reply.content()).isEqualTo("내 답글");
        assertThat(reply.nickname()).isEqualTo("탈퇴한 회원");
    }

    @Test
    void 같은_이메일로_다시_가입해도_예전_글은_이어지지_않는다() {
        String memberId = me.getMemberId();
        withdrawalService.withdraw(memberId, "my-pw", false);

        memberRepository.save(new Member(memberId, "hashed", me.getNickname(), null, Role.MEMBER));

        assertThat(boardService.findBoard(myBoard).markMine(memberId).mine()).isFalse();
        assertThat(boardService.findBoard(myBoard).nickname()).isEqualTo("탈퇴한 회원");
    }

    @Test
    void 추천한_글의_추천_수가_줄고_남의_추천은_그대로다() {
        Member third = member("hashed");
        Long thirdBoard = boardService.saveBoard(new BoardRequestDto("셋째 글", "내용"), third.getMemberId()).getBoardId();
        boardLikeService.like(otherBoard, me.getMemberId());
        boardLikeService.like(otherBoard, third.getMemberId());
        boardLikeService.like(thirdBoard, me.getMemberId());
        boardLikeService.like(myBoard, other.getMemberId()); // 내 글이 받은 추천은 글과 함께 남는다

        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);

        assertThat(List.of(otherBoard, thirdBoard, myBoard)).allSatisfy(id -> assertThat(boardService.findBoard(id).likeCount())
                .isEqualTo(count("SELECT COUNT(*) FROM board_like WHERE board_id = " + id)));
        assertThat(boardService.findBoard(otherBoard).likeCount()).isEqualTo(1L);
        assertThat(boardService.findBoard(thirdBoard).likeCount()).isZero();
        assertThat(boardService.findBoard(myBoard).likeCount()).isEqualTo(1L);
        assertThat(boardService.findBoard(otherBoard).updatedAt()).isNull();
    }

    @Test
    void 신고는_회원과_이메일만_비우고_남긴다() {
        for (Member member : List.of(me, other)) {
            jdbc.update("INSERT INTO report (board_id, member_code, reason, detail, email, created_at) VALUES (?, ?, 'SPAM', '남긴 내용', 'mail@test.com', NOW(6))",
                    otherBoard, member.getMemberCode());
        }
        String mine = "SELECT COUNT(*) FROM report WHERE board_id = " + otherBoard + " AND member_code IS NULL AND email IS NULL AND detail = '남긴 내용'";

        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);

        assertThat(count(mine)).isOne();
        assertThat(count("SELECT COUNT(*) FROM report WHERE email = 'mail@test.com' AND member_code = " + other.getMemberCode())).isOne();
    }

    @Test
    void 비밀번호가_틀리면_아무것도_지우지_않는다() {
        assertThatThrownBy(() -> withdrawalService.withdraw(me.getMemberId(), "wrong", false))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_MISMATCH);

        assertThat(PERSONAL.keySet()).allSatisfy(table -> assertThat(rows(table, me)).as(table).isOne());
        assertThat(boardService.findBoard(myBoard).nickname()).isEqualTo(me.getNickname());
        verifyNoInteractions(sessions);
    }

    @Test
    void 비밀번호가_없는_회원은_본인_확인을_마쳐야_탈퇴한다() {
        Member social = member("");
        personalData(social);
        willThrow(new BusinessException(ErrorCode.IDENTITY_NOT_CONFIRMED)).willDoNothing().given(identityService).consume(social.getMemberId());

        assertThatThrownBy(() -> withdrawalService.withdraw(social.getMemberId(), "my-pw", false))
                .extracting("errorCode").isEqualTo(ErrorCode.IDENTITY_NOT_CONFIRMED);
        assertThat(PERSONAL.keySet()).allSatisfy(table -> assertThat(rows(table, social)).as(table).isOne());
        verifyNoMail(social);

        withdrawalService.withdraw(social.getMemberId(), null, false);
        assertThat(List.of(rows("member", social), rows("member", me))).containsExactly(0, 1);
    }

    @Test
    void 비밀번호가_있는_회원은_본인_확인_표시로_탈퇴할_수_없다() {
        assertThatThrownBy(() -> withdrawalService.withdraw(me.getMemberId(), null, false))
                .extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        assertThat(rows("member", me)).isOne();
        verifyNoInteractions(identityService);
    }

    // --- 탈퇴 완료 메일 (#366) ---

    @Test
    void 탈퇴가_저장된_뒤에_가입한_이메일로_알린다() {
        CompletableFuture<Integer> leftWhenSent = new CompletableFuture<>();
        willAnswer(invocation -> {
            leftWhenSent.complete(rows("member", me)); // 메일은 다른 연결에서 보낸다
            return null;
        }).given(mail).sendMail(eq(me.getMemberId()), eq("[StockRadar] 탈퇴가 끝났습니다"),
                and(contains("탈퇴한 회원으로 보입니다."), contains("본인이 하지 않았다면 이 메일에 답장해 주세요.")));

        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);

        assertThat(leftWhenSent).succeedsWithin(Duration.ofSeconds(10)).isEqualTo(0);
    }

    @Test
    void 탈퇴가_되돌려지면_메일을_보내지_않고_다시_가입도_막지_않는다() {
        int blocked = count("SELECT COUNT(*) FROM withdrawn_account");
        willThrow(new RedisConnectionFailureException("연결 실패")).given(sessions).deleteAllSessions(me.getMemberId());

        assertThatThrownBy(() -> withdrawalService.withdraw(me.getMemberId(), "my-pw", false)).isInstanceOf(RedisConnectionFailureException.class);

        assertThat(rows("member", me)).isOne();
        assertThat(count("SELECT COUNT(*) FROM withdrawn_account")).isEqualTo(blocked);
        verifyNoMail(me);
    }

    @Test
    void 메일을_보내지_못해도_탈퇴되고_로그에_주소가_남지_않는다(CapturedOutput output) {
        willThrow(new MailSendException("rejected: " + me.getMemberId())).given(mail).sendMail(anyString(), anyString(), anyString());

        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);

        assertThat(rows("member", me)).isZero();
        await().untilAsserted(() -> assertThat(output).contains("탈퇴 완료 메일 발송 실패"));
        assertThat(output).doesNotContain(me.getMemberId());
    }

    @Test
    void 이메일이_없는_소셜_계정에는_보내지_않는다() {
        Member social = memberRepository.save(new Member("discord_" + UUID.randomUUID().toString().substring(0, 12), "", UUID.randomUUID().toString().substring(0, 12), "", Role.MEMBER));

        withdrawalService.withdraw(social.getMemberId(), null, false);

        assertThat(rows("member", social)).isZero();
        verifyNoMail(social);
    }

    /** 메일은 따로 도는 작업이 보내므로 잠시 지켜본다. 앞 테스트의 메일이 늦게 올 수 있어 주소로 본다 */
    private void verifyNoMail(Member member) {
        verify(mail, after(500).never()).sendMail(eq(member.getMemberId()), anyString(), anyString());
    }

    // --- 디스코드 서버에서 나가기 (#368) ---

    private static final long SERVER = 100L;

    private void linkDiscord() {
        jdbc.update("UPDATE member SET discord_user_id = ? WHERE member_code = ?", "9" + me.getMemberCode(), me.getMemberCode());
    }

    @Test
    void 고르면_탈퇴가_저장된_뒤에_디스코드_서버에서_내보내고_실패해도_탈퇴된다() {
        linkDiscord();
        Guild server = jda.getGuildById(SERVER);
        CompletableFuture<Integer> leftWhenKicked = new CompletableFuture<>();
        willAnswer(invocation -> {
            leftWhenKicked.complete(rows("member", me)); // 다른 연결에서 본다
            throw new HierarchyException("서버 주인");
        }).given(server).kick(UserSnowflake.fromId("9" + me.getMemberCode()));

        withdrawalService.withdraw(me.getMemberId(), "my-pw", true);

        assertThat(leftWhenKicked).succeedsWithin(Duration.ofSeconds(10)).isEqualTo(0);
        assertThat(rows("member", me)).isZero();
    }

    @Test
    void 고르지_않았거나_디스코드를_연결하지_않았으면_봇을_부르지_않는다() {
        linkDiscord();
        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);
        withdrawalService.withdraw(other.getMemberId(), "my-pw", true); // 화면에는 없지만 값을 직접 보낸 경우

        verify(jda, after(500).never()).getGuildById(SERVER); // 내보내기는 따로 도는 작업이라 잠시 지켜본다
    }

    @Test
    void 탈퇴하지_못하면_디스코드_서버에서도_내보내지_않는다() {
        linkDiscord();
        willThrow(new RedisConnectionFailureException("연결 실패")).given(sessions).deleteAllSessions(me.getMemberId());

        assertThatThrownBy(() -> withdrawalService.withdraw(me.getMemberId(), "my-pw", true)).isInstanceOf(RedisConnectionFailureException.class);

        verify(jda, after(500).never()).getGuildById(SERVER); // 내보내기는 따로 도는 작업이라 잠시 지켜본다
    }

    // --- 탈퇴와 관리자의 답변이 겹칠 때 (#366) ---

    /** 내가 보낸, 아직 답변이 없는 문의 */
    private Long waitingInquiry() {
        jdbc.update("INSERT INTO customer_inquiry (member_id, inquiry_title, inquiry_content, inquiry_category, inquiry_status) VALUES (?, '기다리는 문의', '내용', 1, 0)", me.getMemberCode());
        return jdbc.queryForObject("SELECT MAX(inquiry_id) FROM customer_inquiry WHERE member_id = ?", Long.class, me.getMemberCode());
    }

    private ErrorCode answer(Long inquiryId) {
        try {
            inquiryProcessingService.processInquiry(inquiryId, new CustomerInquiryProcessingRequestDto("답변", null));
            return null;
        } catch (BusinessException e) {
            return e.getErrorCode();
        }
    }

    @Test
    void 탈퇴가_먼저면_답변은_없는_문의가_되고_답변_메일도_나가지_않는다() throws Exception {
        Long inquiryId = waitingInquiry();
        AtomicReference<CompletableFuture<ErrorCode>> answering = new AtomicReference<>();
        // 답변을 지우고 문의를 지우기 직전에 관리자가 답변한다. 문의를 먼저 잠그지 않으면 여기서 교착이 나거나 외래 키에 걸린다
        willAnswer(invocation -> {
            answering.set(CompletableFuture.supplyAsync(() -> answer(inquiryId)));
            Thread.sleep(700);
            return mockingDetails(inquiryRepository).getMockCreationSettings().getDefaultAnswer().answer(invocation); // 원래 저장소를 부른다
        }).given(inquiryRepository).deleteByMemberCode(me.getMemberCode());

        withdrawalService.withdraw(me.getMemberId(), "my-pw", false);

        assertThat(answering.get().get(10, TimeUnit.SECONDS)).isEqualTo(ErrorCode.INQUIRY_NOT_FOUND);
        assertThat(rows("member", me)).isZero();
        assertThat(rows("customer_inquiry", me)).isZero();
        verify(mail, after(1000).times(1)).sendMail(eq(me.getMemberId()), anyString(), anyString()); // 탈퇴 메일 하나뿐이다
        verify(mail).sendMail(eq(me.getMemberId()), eq("[StockRadar] 탈퇴가 끝났습니다"), anyString());
    }

    @Test
    void 답변이_먼저면_탈퇴가_기다렸다가_답변까지_지운다() throws Exception {
        Long inquiryId = waitingInquiry();
        CountDownLatch answered = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        CompletableFuture<Void> answering = CompletableFuture.runAsync(() -> tx.executeWithoutResult(status -> {
            assertThat(answer(inquiryId)).isNull();
            answered.countDown();
            try {
                assertThat(commit.await(10, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }));
        assertThat(answered.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Void> withdrawing = CompletableFuture.runAsync(() -> withdrawalService.withdraw(me.getMemberId(), "my-pw", false));
        Thread.sleep(700);
        assertThat(withdrawing).isNotDone();
        commit.countDown();
        answering.get(10, TimeUnit.SECONDS);
        withdrawing.get(10, TimeUnit.SECONDS);

        assertThat(rows("member", me)).isZero();
        assertThat(count("SELECT COUNT(*) FROM inquiry_processing WHERE inquiry_id = " + inquiryId)).isZero();
    }
}
