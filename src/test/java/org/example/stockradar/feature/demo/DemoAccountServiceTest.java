package org.example.stockradar.feature.demo;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.AuthService;
import org.example.stockradar.feature.auth.service.EmailVerificationService;
import org.example.stockradar.feature.auth.service.MemberService;
import org.example.stockradar.feature.auth.service.MemberWithdrawalService;
import org.example.stockradar.feature.auth.service.PhoneVerificationService;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

/** 체험 계정을 만들고 하루 뒤 지운다 (#196). 외래 키까지 걸리도록 실제 MySQL에서 커밋한다 */
@Testcontainers
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "app.demo.enabled=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({DemoAccountService.class, DemoCleanupScheduler.class, MemberWithdrawalService.class, MemberService.class,
        BoardService.class, CommentService.class})
class DemoAccountServiceTest {

    private static final String IP = "203.0.113.10";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0");

    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean PhoneVerificationService phoneVerificationService;
    @MockitoBean EmailVerificationService emailVerificationService;
    @MockitoBean LoginSessionService sessions;
    @MockitoBean RedisRateLimiter rateLimiter;

    @Autowired DemoAccountService service;
    @Autowired DemoCleanupScheduler scheduler;
    @Autowired MemberRepository members;
    @Autowired BoardService boardService;
    @Autowired CommentService commentService;
    @Autowired JdbcTemplate jdbc;

    private AuthService.LoginResult login() {
        given(rateLimiter.tryAcquire(any(), anyInt(), any())).willReturn(true);
        return service.login(IP);
    }

    private String member(String memberId, String discordUserId) {
        Member member = new Member(memberId, "", "이름", null, Role.MEMBER);
        member.setDiscordUserId(discordUserId);
        return members.save(member).getMemberId();
    }

    private void age(String memberId, int hours) {
        jdbc.update("UPDATE member SET created_at = ? WHERE member_id = ?", LocalDateTime.now().minusHours(hours), memberId);
    }

    private Long post(String memberId) {
        return boardService.saveBoard(new BoardRequestDto("제목", "내용"), memberId).getBoardId();
    }

    @Test
    void 누를_때마다_새_계정으로_로그인한다() {
        AuthService.LoginResult first = login();
        AuthService.LoginResult second = login();

        assertThat(first.memberId()).isNotEqualTo(second.memberId());
        assertThat(first.role()).isEqualTo("MEMBER");
        assertThat(members.findByMemberId(first.memberId()).hasPassword()).isFalse();
        verify(sessions).saveSession(first.sessionId(), first.memberId(), false);
    }

    @Test
    void 한_IP에서_너무_많이_만들면_막고_계정을_만들지_않는다() {
        given(rateLimiter.tryAcquire(eq("DEMO_LOGIN_IP:" + IP), anyInt(), any())).willReturn(false);
        long before = members.count();

        assertThatThrownBy(() -> service.login(IP)).extracting("errorCode").isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        assertThat(members.count()).isEqualTo(before);
    }

    @Test
    void 하루가_지난_체험_계정만_쓴_글과_댓글까지_지운다() {
        String expired = login().memberId();
        String recent = login().memberId();
        String linked = login().memberId();
        members.save(withDiscord(linked, "discord-1"));
        String emailMember = member("demo_user@example.com", null);
        String socialMember = member("discord_123", "123");
        Long othersPost = post(emailMember);
        Long expiredPost = post(expired);
        commentService.insertComment(CommentRequestDto.builder().boardId(othersPost).content("체험 댓글").build(), expired);
        commentService.insertComment(CommentRequestDto.builder().boardId(othersPost).content("남는 댓글").build(), socialMember);
        for (String memberId : new String[]{expired, linked, emailMember, socialMember}) {
            age(memberId, 25);
        }
        age(recent, 23);

        scheduler.deleteExpiredAccounts();

        assertThat(members.findByMemberId(expired)).isNull();
        assertThat(new String[]{recent, linked, emailMember, socialMember}).allSatisfy(id -> assertThat(members.findByMemberId(id)).isNotNull());
        assertThatThrownBy(() -> boardService.findBoard(expiredPost)).extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
        assertThat(commentService.getComments(othersPost, PageRequest.of(0, 10), null).getContent())
                .extracting("content").containsExactly("남는 댓글");
        assertThat(boardService.findBoard(othersPost).getCommentCount()).isEqualTo(1);
        verify(sessions).deleteAllSessions(expired);
    }

    private Member withDiscord(String memberId, String discordUserId) {
        Member member = members.findByMemberId(memberId);
        member.setDiscordUserId(discordUserId);
        return member;
    }
}
