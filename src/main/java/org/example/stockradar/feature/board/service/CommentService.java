package org.example.stockradar.feature.board.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.board.dto.CommentDeleteRequestDto;
import org.example.stockradar.feature.board.dto.CommentEditRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.dto.CommentResponseDto;
import org.example.stockradar.feature.board.dto.MyCommentDto;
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
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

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
    private final ReportCloser reportCloser;

    /** 회원 댓글. parentId가 있으면 답글이다 (#259). 새 댓글의 번호를 돌려준다 */
    @Transactional(rollbackFor = Exception.class)
    public Long insertComment(CommentRequestDto request, String memberId) {
        Board board = findBoard(request.getBoardId());
        checkParent(request);
        Member member = memberRepository.findByMemberId(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        return save(request, board, Comments.builder().member(member));
    }

    /**
     * 비회원 댓글과 답글 (#215). 로그인하지 않은 사람이 닉네임·비밀번호를 넣었을 때만 부른다.
     * ip는 관리자만 보고 3개월 뒤 지운다 (ADR 0023)
     */
    @Transactional(rollbackFor = Exception.class)
    public Long insertGuestComment(CommentRequestDto request, String ip) {
        Board board = findBoard(request.getBoardId());
        checkParent(request); // 거절할 답글로 횟수 제한을 쓰지 않게 먼저 본다
        String passwordHash = guard.admitGuestComment(request.getGuestNickname(), request.getGuestPassword(), ip, request.getContent());
        return save(request, board, Comments.builder()
                .guestNickname(request.getGuestNickname())
                .guestPassword(passwordHash)
                .guestIp(ip));
    }

    private Board findBoard(Long boardId) {
        return boardRepository.findByBoardIdAndDeletedAtIsNull(boardId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
    }

    /** 답글은 같은 글의 지우지 않은 댓글에만, 한 단계만 단다 (#259) */
    private void checkParent(CommentRequestDto request) {
        if (request.getParentId() == null) {
            return;
        }
        Comments parent = commentRepository.findByCommentIdAndDeletedAtIsNull(request.getParentId())
                .filter(c -> c.getBoard().getBoardId().equals(request.getBoardId()))
                .orElseThrow(CommentService::parentGone);
        if (parent.getParentId() != null) {
            throw new BusinessException(ErrorCode.REPLY_NOT_ALLOWED, "답글에는 답글을 쓸 수 없습니다.");
        }
    }

    private static BusinessException parentGone() {
        return new BusinessException(ErrorCode.REPLY_NOT_ALLOWED, "지웠거나 없는 댓글에는 답글을 쓸 수 없습니다.");
    }

    /**
     * 댓글 수를 먼저 올린다 (#107): 게시글 행 배타 락을 먼저 잡아야 INSERT의 FK 확인과 엇갈려 데드락이 나지 않는다.
     * 댓글 삭제도 글 행을 먼저 잠그므로, 잠근 뒤 부모가 남아 있으면 답글을 저장할 때까지 지워지지 않는다 (#259)
     */
    private Long save(CommentRequestDto request, Board board, Comments.CommentsBuilder comment) {
        boardRepository.incrementCommentCount(board.getBoardId());
        if (request.getParentId() != null && commentRepository.findForReply(request.getParentId()).isEmpty()) {
            throw parentGone();
        }
        return commentRepository.save(comment
                .content(request.getContent())
                .board(board)
                .parentId(request.getParentId())
                .createdAt(LocalDateTime.now())
                .build()).getCommentId();
    }

    /** 댓글이 있는 목록의 쪽 (0부터). 저장이 끝난 뒤 부른다 (#259) */
    @Transactional(readOnly = true)
    public int findPage(Long commentId, int pageSize) {
        return (int) (commentRepository.countBefore(commentId) / pageSize);
    }

    /**
     * 댓글 목록 (#259): 댓글을 오래된 순으로 나누고 그 답글을 모두 함께 준다. 답글은 한 번에 읽는다.
     * 지운 댓글은 답글이 남아 있을 때만 자리를 남긴다. viewerId: 로그인한 회원의 memberId, 비로그인은 null
     */
    @Transactional(readOnly = true)
    public Page<CommentResponseDto> getComments(Long boardId, Pageable pageable, String viewerId) {
        Board board = findBoard(boardId); // 지운 글의 댓글은 보이지 않는다 (#205)
        // 비회원이 썼거나 탈퇴한 회원의 글이면 null
        Long postWriter = board.getMember() == null ? null : board.getMember().getMemberCode();
        Page<Comments> comments = commentRepository.findVisible(boardId, pageable);
        List<Long> ids = comments.map(Comments::getCommentId).getContent();
        Map<Long, List<CommentResponseDto>> replies = ids.isEmpty() ? Map.of()
                : commentRepository.findReplies(ids).stream().collect(Collectors.groupingBy(Comments::getParentId,
                        Collectors.mapping(reply -> toDto(reply, viewerId, postWriter, List.of()), Collectors.toList())));
        return comments.map(comment -> toDto(comment, viewerId, postWriter, replies.getOrDefault(comment.getCommentId(), List.of())));
    }

    private static CommentResponseDto toDto(Comments comment, String viewerId, Long postWriter, List<CommentResponseDto> replies) {
        CommentResponseDto.CommentResponseDtoBuilder dto = CommentResponseDto.builder()
                .commentId(comment.getCommentId())
                .createdAt(comment.getCreatedAt())
                .replies(replies);
        if (comment.getDeletedAt() != null) {
            return dto.deleted(true).content("").nickname("").build(); // 지운 내용과 작성자는 응답에 넣지 않는다
        }
        Member member = comment.getMember();
        return dto.content(comment.getContent())
                .updatedAt(comment.getUpdatedAt())
                .nickname(member != null ? member.getNickname() : comment.isGuest() ? comment.getGuestNickname() : Member.WITHDRAWN_NAME)
                .guest(comment.isGuest())
                .postWriter(member != null && postWriter != null && postWriter.equals(member.getMemberCode()))
                .mine(viewerId != null && member != null && viewerId.equals(member.getMemberId()))
                .build();
    }

    /**
     * 댓글과 답글 고치기 (#344). 회원 댓글은 쓴 사람만, 비회원 댓글은 로그인과 관계없이 댓글 비밀번호로 고친다.
     * 관리자도 남의 댓글은 고치지 못한다. 확인하는 사이 지워졌으면 아무것도 바꾸지 않고 404를 준다
     */
    @Transactional(rollbackFor = Exception.class)
    public void editComment(Long commentId, CommentEditRequestDto request, String memberId) {
        Comments comment = commentRepository.findByCommentIdAndDeletedAtIsNull(commentId)
                .filter(c -> c.getBoard().getDeletedAt() == null) // 지운 글의 댓글은 보이지 않는다 (#205)
                .orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND));
        if (comment.isGuest()) {
            if (!matchesGuest(comment, request.guestPassword())) {
                throw new BusinessException(ErrorCode.PASSWORD_MISMATCH, "비밀번호가 올바르지 않습니다.");
            }
            guard.rejectLinks(request.content());
        } else {
            checkOwner(comment, memberId, "작성자만 수정할 수 있습니다.");
            guard.confirmEdit(comment.getMember(), request.accountPassword());
        }
        if (commentRepository.edit(commentId, request.content(), LocalDateTime.now()) == 0) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }
    }

    // 댓글 소프트 삭제: deletedAt만 채운다
    @Transactional(rollbackFor = Exception.class)
    public void softDeleteComment(CommentDeleteRequestDto request, String memberId) {
        Comments comment = commentRepository.findByCommentIdAndDeletedAtIsNull(request.getCommentId())
                .orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND));
        if (!matchesPassword(comment, request.getPassword(), memberId)) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
        }

        softDelete(comment, false);
    }

    /** 내가 쓴 댓글과 답글, 최신순 (#263) */
    @Transactional(readOnly = true)
    public Page<MyCommentDto> findMyComments(String memberId, Pageable pageable) {
        return commentRepository.findMine(memberId, pageable);
    }

    /**
     * 비밀번호가 맞는지만 본다 (#261). 화면이 고치거나 지우기 전에 부른다.
     * 틀린 횟수는 수정·삭제와 함께 세고, 수정과 삭제는 비밀번호를 다시 확인한다
     */
    @Transactional(readOnly = true)
    public boolean checkPassword(Long commentId, String password, String memberId) {
        Comments comment = commentRepository.findByCommentIdAndDeletedAtIsNull(commentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND));
        return matchesPassword(comment, password, memberId);
    }

    private boolean matchesPassword(Comments comment, String password, String memberId) {
        if (comment.isGuest()) {
            return matchesGuest(comment, password);
        }
        // 작성자 본인만 삭제 가능 (로그인한 memberId와 작성자 일치 + 비밀번호 재확인. 비밀번호가 없는 소셜 회원은 건너뛴다, #168)
        checkOwner(comment, memberId, "작성자만 삭제할 수 있습니다.");
        return guard.matchesMember(comment.getMember(), password);
    }

    /** 비회원 댓글은 로그인과 관계없이 댓글 비밀번호로만 고치고 지운다 (#215) */
    private boolean matchesGuest(Comments comment, String password) {
        return guard.matchesGuest("COMMENT:" + comment.getCommentId(), password, comment.getGuestPassword());
    }

    private static void checkOwner(Comments comment, String memberId, String message) {
        if (memberId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "로그인 해주세요.");
        }
        if (comment.getMember() == null || !comment.getMember().getMemberId().equals(memberId)) {
            throw new BusinessException(ErrorCode.NOT_AUTHOR, message);
        }
    }

    /** 관리자 삭제 (#205): 작성자와 비밀번호를 보지 않고 지운다 */
    @Transactional(rollbackFor = Exception.class)
    public void deleteCommentByAdmin(Long commentId) {
        Comments comment = commentRepository.findByCommentIdAndDeletedAtIsNull(commentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND));
        softDelete(comment, true);
        log.info("관리자가 댓글 삭제: commentId={}", commentId);
    }

    /** 관리자가 지운 댓글을 되살린다 (#353). 지울 때와 같이 글 행을 먼저 잠근다 (#107). 신고 기록은 그대로 둔다 */
    @Transactional(rollbackFor = Exception.class)
    public void restoreCommentByAdmin(Long commentId) {
        Long boardId = commentRepository.findById(commentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND))
                .getBoard().getBoardId();
        if (boardRepository.findForLike(boardId).isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_RESTORABLE, "댓글이 달린 글이 지워져 있습니다. 글을 먼저 되살려 주세요.");
        }
        if (commentRepository.restore(commentId) == 0) {
            throw new BusinessException(ErrorCode.NOT_RESTORABLE);
        }
        boardRepository.incrementCommentCount(boardId);
        log.info("관리자가 댓글 되살림: commentId={}", commentId);
    }

    /** 관리자용 작성 IP (#215). 지운 댓글도 본다. 회원 댓글이거나 3개월이 지나 지웠으면 null */
    @Transactional(readOnly = true)
    public String findGuestIp(Long commentId) {
        return commentRepository.findById(commentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.COMMENT_NOT_FOUND))
                .getGuestIp();
    }

    /**
     * 글 행을 먼저 잠그고(댓글 수를 줄이고) 댓글을 지운다. 답글 쓰기와 순서가 같아야 서로 기다리다 멈추지 않는다 (#259).
     * 그사이 다른 요청이 먼저 지웠으면 예외로 되돌려 댓글 수가 두 번 줄지 않는다 (#205)
     */
    private void softDelete(Comments comment, boolean byAdmin) {
        boardRepository.decrementCommentCount(comment.getBoard().getBoardId());
        if (commentRepository.softDelete(comment.getCommentId(), LocalDateTime.now(), byAdmin) == 0) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }
        reportCloser.commentDeleted(comment.getCommentId());
    }

}
