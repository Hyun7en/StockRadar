package org.example.stockradar.feature.board.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.board.dto.CommentDeleteRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.dto.CommentResponseDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.Comments;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * @author Hyun7en
 */

@Slf4j
@Service
@RequiredArgsConstructor
public class CommentService {

    private final CommentRepository commentRepository;
    private final BoardRepository boardRepository;
    private final MemberRepository memberRepository;
    private final BoardWriteGuard guard;

    // 댓글 삽입: 로그인한 회원의 memberId를 사용하여 Board와 Member 엔터티를 조회 후 설정
    @Transactional(rollbackFor = Exception.class)
    public CommentRequestDto insertComment(CommentRequestDto commentRequestDto, String memberId) {
        // boardId를 이용해 Board 엔터티 조회
        Board board = boardRepository.findByBoardIdAndDeletedAtIsNull(commentRequestDto.getBoardId())
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));

        // 전달받은 memberId를 이용해 Member 엔터티 조회
        Member member = memberRepository.findByMemberId(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }

        // 댓글 수를 먼저 올린다 (#107): 게시글 행 배타 락을 먼저 잡아야 아래 INSERT의 FK 확인과 엇갈려 데드락이 나지 않는다
        boardRepository.incrementCommentCount(board.getBoardId());

        // Comments 엔터티 생성 (setter 없이 빌더 패턴과 도메인 메서드 활용)
        Comments comment = Comments.builder()
                .content(commentRequestDto.getContent())
                .board(board)
                .member(member)
                .createdAt(LocalDateTime.now())
                .build();

        Comments savedComment = commentRepository.save(comment);

        return CommentRequestDto.builder()
                .boardId(savedComment.getBoard().getBoardId())
                .content(savedComment.getContent())
                .build();
    }

    /**
     * 비회원 댓글 등록 (#215). 로그인하지 않은 사람이 닉네임·비밀번호를 넣었을 때만 부른다.
     * ip는 관리자만 보고 3개월 뒤 지운다 (ADR 0023)
     */
    @Transactional(rollbackFor = Exception.class)
    public CommentRequestDto insertGuestComment(CommentRequestDto request, String ip) {
        Board board = boardRepository.findByBoardIdAndDeletedAtIsNull(request.getBoardId())
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
        String passwordHash = guard.admitGuestComment(request.getGuestNickname(), request.getGuestPassword(), ip, request.getContent());

        // 회원 댓글과 같은 순서: 게시글 행 락을 먼저 잡는다 (#107)
        boardRepository.incrementCommentCount(board.getBoardId());
        commentRepository.save(Comments.builder()
                .content(request.getContent())
                .board(board)
                .guestNickname(request.getGuestNickname())
                .guestPassword(passwordHash)
                .guestIp(ip)
                .createdAt(LocalDateTime.now())
                .build());

        return CommentRequestDto.builder()
                .boardId(board.getBoardId())
                .content(request.getContent())
                .build();
    }

    // 댓글 목록 조회 (페이징 처리, 소프트 삭제된 댓글 제외). viewerId: 로그인한 회원의 memberId, 비로그인은 null
    @Transactional(readOnly = true)
    public Page<CommentResponseDto> getComments(Long boardId, Pageable pageable, String viewerId) {
        // 지운 글의 댓글은 보이지 않는다 (#205)
        boardRepository.findByBoardIdAndDeletedAtIsNull(boardId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
        return commentRepository.findByBoardBoardIdAndDeletedAtIsNull(boardId, pageable)
                .map(comment -> CommentResponseDto.builder()
                        .nickname(comment.getMember() != null ? comment.getMember().getNickname()
                                : comment.isGuest() ? comment.getGuestNickname() : Member.WITHDRAWN_NAME)
                        .guest(comment.isGuest())
                        .commentId(comment.getCommentId())
                        .content(comment.getContent())
                        .createdAt(comment.getCreatedAt())
                        .mine(viewerId != null && comment.getMember() != null
                                && viewerId.equals(comment.getMember().getMemberId()))
                        .build());
    }

    // 댓글 소프트 삭제: 도메인 메서드 softDelete()를 호출하여 deletedAt 필드를 갱신
    @Transactional(rollbackFor = Exception.class)
    public boolean softDeleteComment(CommentDeleteRequestDto request, String memberId) {
        Long commentId = request.getCommentId();
        String password = request.getPassword();

        // commentId에 해당하는 댓글 조회
        Comments comment = commentRepository.findByCommentIdAndDeletedAtIsNull(commentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND));

        if (comment.isGuest()) {
            // 비회원 댓글은 로그인과 관계없이 댓글 비밀번호로만 지운다 (#215)
            if (!guard.matchesGuest("COMMENT:" + commentId, password, comment.getGuestPassword())) {
                return false;
            }
        } else {
            // 작성자 본인만 삭제 가능 (로그인한 memberId와 작성자 일치 + 비밀번호 재확인. 비밀번호가 없는 소셜 회원은 건너뛴다, #168)
            if (memberId == null) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED, "로그인 해주세요.");
            }
            if (comment.getMember() == null || !comment.getMember().getMemberId().equals(memberId)) {
                throw new BusinessException(ErrorCode.NOT_AUTHOR, "작성자만 삭제할 수 있습니다.");
            }
            if (!guard.matchesMember(comment.getMember(), password)) {
                return false;
            }
        }

        softDelete(comment);
        return true;
    }

    /** 관리자 삭제 (#205): 작성자와 비밀번호를 보지 않고 지운다 */
    @Transactional(rollbackFor = Exception.class)
    public void deleteCommentByAdmin(Long commentId) {
        Comments comment = commentRepository.findByCommentIdAndDeletedAtIsNull(commentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND));
        softDelete(comment);
        log.info("관리자가 댓글 삭제: commentId={}", commentId);
    }

    /** 관리자용 작성 IP (#215). 지운 댓글도 본다. 회원 댓글이거나 3개월이 지나 지웠으면 null */
    @Transactional(readOnly = true)
    public String findGuestIp(Long commentId) {
        return commentRepository.findById(commentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND))
                .getGuestIp();
    }

    private void softDelete(Comments comment) {
        // 도메인 메서드 softDelete()를 호출하여 deletedAt 필드를 갱신
        comment.softDelete();
        commentRepository.save(comment);

        // 댓글 삭제 후 게시글의 댓글 수 감소 (#107: 쿼리로 줄여 게시글 수정 시각이 바뀌지 않게)
        boardRepository.decrementCommentCount(comment.getBoard().getBoardId());
    }

}
