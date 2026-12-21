package org.example.stockradar.feature.demo;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.AuthService.LoginResult;
import org.example.stockradar.feature.auth.service.MemberWithdrawalService;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.board.dto.CommentDeleteRequestDto;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.UUID;

/**
 * 가입 없이 둘러보는 체험 계정 (ADR 0021). 누를 때마다 새로 만들어 방문자끼리 데이터가 섞이지 않게 하고, 하루 뒤 지운다.
 * 이메일과 비밀번호가 없는 일반 회원이라, 로그인한 뒤에는 다른 회원과 똑같이 처리된다.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty("app.demo.enabled")
public class DemoAccountService {

    /** MemberRepository.findExpiredDemoMemberIds가 이 앞부분으로 찾는다 */
    private static final String ID_PREFIX = "demo_";
    private static final int IP_MAX = 20;
    private static final Duration IP_WINDOW = Duration.ofHours(1);

    private final MemberRepository memberRepository;
    private final LoginSessionService loginSessionService;
    private final RedisRateLimiter rateLimiter;
    private final BoardRepository boardRepository;
    private final CommentRepository commentRepository;
    private final BoardService boardService;
    private final CommentService commentService;
    private final MemberWithdrawalService memberWithdrawalService;

    public LoginResult login(String clientIp) {
        if (!rateLimiter.tryAcquire("DEMO_LOGIN_IP:" + clientIp, IP_MAX, IP_WINDOW)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "체험 계정을 너무 많이 만들었습니다. 잠시 후 다시 시도해주세요.");
        }
        String code = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        Member member = memberRepository.save(
                new Member(ID_PREFIX + code, "", "체험 회원 " + code.substring(0, 4), null, Role.MEMBER));

        String sessionId = UUID.randomUUID().toString();
        loginSessionService.saveSession(sessionId, member.getMemberId(), false);
        return new LoginResult(member.getMemberId(), member.getRole().name(), sessionId);
    }

    /** 본인이 글과 댓글을 모두 지우고 탈퇴한 것과 같다. 탈퇴만 하면 누가 썼는지 모르는 글이 계속 남는다 */
    @Transactional
    public void delete(String memberId) {
        for (Long boardId : boardRepository.findIdsByMemberId(memberId)) {
            boardService.deleteBoard(boardId, null, memberId);
        }
        for (Long commentId : commentRepository.findIdsByMemberId(memberId)) {
            commentService.softDeleteComment(new CommentDeleteRequestDto(commentId, null), memberId);
        }
        memberWithdrawalService.withdraw(memberId, null);
    }
}
