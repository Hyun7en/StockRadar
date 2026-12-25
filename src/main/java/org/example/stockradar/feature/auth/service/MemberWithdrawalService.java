package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.repository.BoardImageRepository;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.example.stockradar.feature.board.repository.ReportRepository;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryProcessingRepository;
import org.example.stockradar.feature.inquiry.repository.CustomerInquiryRepository;
import org.example.stockradar.feature.notification.repository.InterestProductRepository;
import org.example.stockradar.feature.notification.repository.NotificationLogRepository;
import org.example.stockradar.feature.notification.repository.NotificationSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 탈퇴 (ADR 0017). 회원 행까지 실제로 지워 개인정보를 남기지 않는다.
 * 게시글과 댓글은 작성자만 비워 남기고, 화면에는 "탈퇴한 회원"으로 나온다. 추천은 지우고 그 글의 추천 수를 줄인다 (#257).
 * 신고는 회원과 이메일만 비워 남긴다 (#265). 글에 붙은 사진도 올린 회원만 비워 남기고, 붙지 않은 사진은 하루 뒤 지워진다 (#275).
 * 회원을 참조하는 테이블을 새로 만들면 여기에도 넣어야 한다 (안 넣으면 외래 키 때문에 탈퇴가 실패한다).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberWithdrawalService {

    private final MemberService memberService;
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

    /** @param password 소셜 로그인으로만 가입해 비밀번호가 없는 회원은 확인하지 않는다 */
    @Transactional
    public void withdraw(String memberId, String password) {
        Member member = memberService.findMember(memberId);
        if (member.hasPassword()) {
            memberService.confirmPassword(member, password);
        }
        Long memberCode = member.getMemberCode();

        boardRepository.clearMember(memberCode);
        boardImageRepository.clearMember(memberCode);
        boardRepository.lockLikedBoards(memberCode);
        boardRepository.decrementLikeCounts(memberCode);
        boardRepository.deleteLikes(memberCode);
        commentRepository.clearMember(memberCode);
        reportRepository.clearMember(memberCode);
        inquiryProcessingRepository.deleteByMemberCode(memberCode);
        inquiryRepository.deleteByMemberCode(memberCode);
        interestProductRepository.deleteByMemberCode(memberCode);
        notificationSettingRepository.deleteByMemberCode(memberCode);
        notificationLogRepository.deleteByMemberCode(memberCode);
        memberRepository.deleteRowByMemberCode(memberCode);

        loginSessionService.deleteAllSessions(memberId);
        log.info("회원 탈퇴: memberCode={}", memberCode);
    }
}
