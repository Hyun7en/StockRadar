package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.DiscordServerLeaver.Leaving;
import org.example.stockradar.feature.auth.service.WithdrawalMailer.Withdrawn;
import org.example.stockradar.feature.board.repository.BoardImageRepository;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.example.stockradar.feature.board.repository.ReportRepository;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryProcessingRepository;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryRepository;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.feature.notification.repository.NotificationLogRepository;
import org.example.stockradar.feature.notification.repository.NotificationSettingRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 탈퇴 (ADR 0017). 회원 행까지 실제로 지워 개인정보를 남기지 않는다. 다시 가입을 막을 값만 30일 동안 남긴다 (#367).
 * 게시글과 댓글은 작성자만 비워 남기고, 화면에는 "탈퇴한 회원"으로 나온다. 추천은 지우고 그 글의 추천 수를 줄인다 (#257).
 * 신고는 회원과 이메일만 비워 남긴다 (#265). 글에 붙은 사진도 올린 회원만 비워 남기고, 붙지 않은 사진은 하루 뒤 지워진다 (#275).
 * 회원을 참조하는 테이블을 새로 만들면 여기에도 넣어야 한다 (안 넣으면 외래 키 때문에 탈퇴가 실패한다).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberWithdrawalService {

    private final MemberService memberService;
    private final WithdrawalIdentityService identityService;
    private final WithdrawnAccountService withdrawnAccounts;
    private final MemberRepository memberRepository;
    private final BoardRepository boardRepository;
    private final BoardImageRepository boardImageRepository;
    private final CommentRepository commentRepository;
    private final ReportRepository reportRepository;
    private final CustomerInquiryRepository inquiryRepository;
    private final CustomerInquiryProcessingRepository inquiryProcessingRepository;
    private final InterestProductRepository interestProductRepository;
    private final NotificationSettingRepository notificationSettingRepository;
    private final NotificationLogRepository notificationLogRepository;
    private final LoginSessionService loginSessionService;
    private final ApplicationEventPublisher events;

    /**
     * @param password           비밀번호가 없는 소셜 회원은 보지 않는다. 대신 미리 본인 확인을 마쳐야 한다 (#366)
     * @param leaveDiscordServer StockRadar 디스코드 서버에서도 나갈지. 디스코드를 연결하지 않았으면 보지 않는다 (#368)
     */
    @Transactional
    public void withdraw(String memberId, String password, boolean leaveDiscordServer) {
        Member member = memberService.findMember(memberId);
        if (member.hasPassword()) {
            memberService.confirmPassword(member, password);
        } else {
            identityService.consume(memberId);
        }
        Long memberCode = member.getMemberCode();
        withdrawnAccounts.block(member);

        boardRepository.clearMember(memberCode);
        boardImageRepository.clearMember(memberCode);
        boardRepository.lockLikedBoards(memberCode);
        boardRepository.decrementLikeCounts(memberCode);
        boardRepository.deleteLikes(memberCode);
        commentRepository.clearMember(memberCode);
        reportRepository.clearMember(memberCode);
        // 관리자의 답변도 문의를 먼저 잠근다. 답변이 먼저면 기다렸다가 함께 지우고, 탈퇴가 먼저면 답변은 없는 문의가 된다 (#366)
        inquiryRepository.lockByMemberCode(memberCode);
        inquiryProcessingRepository.deleteByMemberCode(memberCode);
        inquiryRepository.deleteByMemberCode(memberCode);
        interestProductRepository.deleteByMemberCode(memberCode);
        notificationSettingRepository.deleteByMemberCode(memberCode);
        notificationLogRepository.deleteByMemberCode(memberCode);
        memberRepository.deleteRowByMemberCode(memberCode);

        loginSessionService.deleteAllSessions(memberId);
        if (member.hasEmail()) {
            events.publishEvent(new Withdrawn(memberId));
        }
        if (leaveDiscordServer && member.getDiscordUserId() != null) {
            events.publishEvent(new Leaving(member.getDiscordUserId()));
        }
        log.info("회원 탈퇴: memberCode={}", memberCode);
    }
}
