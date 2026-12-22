package org.example.stockradar.feature.board.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** 비회원 글·댓글의 입력 규칙, 횟수 제한, 비밀번호 확인 (#215, #216) */
class BoardWriteGuardTest {

    private final MemberRepository members = mock(MemberRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final RedisRateLimiter limiter = mock(RedisRateLimiter.class);
    private final BoardWriteGuard guard = new BoardWriteGuard(members, encoder, limiter);

    @BeforeEach
    void setUp() {
        given(limiter.tryAcquire(anyString(), anyInt(), any())).willReturn(true);
        given(encoder.encode("1234")).willReturn("hashed");
    }

    private static ErrorCode code(Throwable e) {
        return ((BusinessException) e).getErrorCode();
    }

    @Test
    void 규칙에_맞으면_횟수를_세고_암호화한_비밀번호를_준다() {
        assertThat(guard.admitGuestPost("손님", "1234", "1.2.3.4", "제목", "내용")).isEqualTo("hashed");

        verify(limiter).tryAcquire("GUEST_POST_IP:1.2.3.4", 5, Duration.ofHours(1));
        verify(limiter).tryAcquire("GUEST_WRITE_ALL", 200, Duration.ofHours(1));
    }

    @Test
    void 댓글은_IP별로_10분에_10개() {
        assertThat(guard.admitGuestComment("손님", "1234", "1.2.3.4", "댓글")).isEqualTo("hashed");

        verify(limiter).tryAcquire("GUEST_COMMENT_IP:1.2.3.4", 10, Duration.ofMinutes(10));
        verify(limiter).tryAcquire("GUEST_WRITE_ALL", 200, Duration.ofHours(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "공 백", "관리자님", "비회원1", "<b>x</b>"})
    void 닉네임_규칙에_맞지_않으면_거절한다(String nickname) {
        assertThatThrownBy(() -> guard.admitGuestPost(nickname, "1234", "1.2.3.4", "제목", "내용"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.INVALID_INPUT);
        verifyNoInteractions(limiter);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "unknown", "1.2.3.4, 5.6.7.8", "<script>", "1111111111111111111111111111111111111111111111"})
    void 접속_IP가_IP_형식이_아니면_횟수를_세지_않고_거절한다(String ip) {
        assertThatThrownBy(() -> guard.admitGuestPost("손님", "1234", ip, "제목", "내용"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> guard.admitGuestComment("손님", "1234", ip, "댓글"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.INVALID_INPUT);
        verifyNoInteractions(limiter);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.2.3.4", "2001:db8::1", "0:0:0:0:0:0:0:1", "::ffff:203.0.113.7"})
    void IPv4와_IPv6는_받는다(String ip) {
        assertThat(guard.admitGuestPost("손님", "1234", ip, "제목", "내용")).isEqualTo("hashed");
    }

    @Test
    void 회원이_쓰는_닉네임은_쓸_수_없다() {
        given(members.existsByNickname("홍길동")).willReturn(true);

        assertThatThrownBy(() -> guard.admitGuestPost("홍길동", "1234", "1.2.3.4", "제목", "내용"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.DUPLICATE_NICKNAME);
        verifyNoInteractions(limiter);
    }

    @Test
    void 비밀번호는_4자_이상_72바이트_이하() {
        assertThatThrownBy(() -> guard.admitGuestPost("손님", "123", "1.2.3.4", "제목", "내용"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> guard.admitGuestPost("손님", null, "1.2.3.4", "제목", "내용"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.INVALID_INPUT);
        // 한글은 한 글자가 3바이트라 25자면 75바이트
        assertThatThrownBy(() -> guard.admitGuestPost("손님", "가".repeat(25), "1.2.3.4", "제목", "내용"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.INVALID_INPUT);
        given(encoder.encode("가".repeat(24))).willReturn("hashed24");
        assertThat(guard.admitGuestPost("손님", "가".repeat(24), "1.2.3.4", "제목", "내용")).isEqualTo("hashed24");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://a.com", "HTTPS://a.com", "보러 오세요 www.a.com", "WWW.A.COM"})
    void 비회원은_제목과_본문에_링크를_넣을_수_없다(String text) {
        assertThatThrownBy(() -> guard.admitGuestPost("손님", "1234", "1.2.3.4", text, "내용"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.GUEST_LINK_NOT_ALLOWED);
        assertThatThrownBy(() -> guard.admitGuestPost("손님", "1234", "1.2.3.4", "제목", text))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.GUEST_LINK_NOT_ALLOWED);
        assertThatThrownBy(() -> guard.admitGuestComment("손님", "1234", "1.2.3.4", text))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.GUEST_LINK_NOT_ALLOWED);
        verifyNoInteractions(limiter);
    }

    @Test
    void IP_한도를_넘으면_429이고_사이트_전체_횟수는_세지_않는다() {
        given(limiter.tryAcquire(eq("GUEST_POST_IP:1.2.3.4"), anyInt(), any())).willReturn(false);

        assertThatThrownBy(() -> guard.admitGuestPost("손님", "1234", "1.2.3.4", "제목", "내용"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        verify(limiter, never()).tryAcquire(eq("GUEST_WRITE_ALL"), anyInt(), any());
        verify(encoder, never()).encode(any());
    }

    @Test
    void 사이트_전체_한도를_넘으면_비회원은_잠시_못_쓴다() {
        given(limiter.tryAcquire(eq("GUEST_WRITE_ALL"), anyInt(), any())).willReturn(false);

        assertThatThrownBy(() -> guard.admitGuestComment("손님", "1234", "1.2.3.4", "댓글"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 비회원_비밀번호를_틀리면_글마다_세고_10번이면_막는다() {
        given(encoder.matches("1234", "hashed")).willReturn(true);

        assertThat(guard.matchesGuest("BOARD:7", "wrong", "hashed")).isFalse();
        verify(limiter).tryAcquire("GUEST_PW_FAIL:BOARD:7", 10, Duration.ofMinutes(15));
        assertThat(guard.matchesGuest("BOARD:7", null, "hashed")).isFalse();
        assertThat(guard.matchesGuest("BOARD:7", "1234", "hashed")).isTrue();
        verify(limiter).reset("GUEST_PW_FAIL:BOARD:7");

        given(limiter.isBlocked("GUEST_PW_FAIL:BOARD:7", 10)).willReturn(true);
        assertThatThrownBy(() -> guard.matchesGuest("BOARD:7", "1234", "hashed"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 회원_비밀번호는_비밀번호_변경_탈퇴와_같은_횟수를_센다() {
        Member me = new Member("me@test.com", "member-hash", "나", null, Role.MEMBER);
        given(encoder.matches("pw", "member-hash")).willReturn(true);

        assertThat(guard.matchesMember(me, "wrong")).isFalse();
        verify(limiter).tryAcquire("PW_CONFIRM_FAIL:me@test.com", 5, Duration.ofMinutes(15));
        assertThat(guard.matchesMember(me, "pw")).isTrue();
        verify(limiter).reset("PW_CONFIRM_FAIL:me@test.com");

        given(limiter.isBlocked("PW_CONFIRM_FAIL:me@test.com", 5)).willReturn(true);
        assertThatThrownBy(() -> guard.matchesMember(me, "pw"))
                .extracting(BoardWriteGuardTest::code).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 비밀번호가_없는_소셜_회원은_확인하지_않는다() {
        Member social = new Member("s@test.com", null, "소셜", null, Role.MEMBER);

        assertThat(guard.matchesMember(social, null)).isTrue();
        verifyNoInteractions(limiter, encoder);
    }
}
