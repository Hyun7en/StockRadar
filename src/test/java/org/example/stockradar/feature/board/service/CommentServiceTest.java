package org.example.stockradar.feature.board.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.CommentDeleteRequestDto;
import org.example.stockradar.feature.board.dto.CommentRequestDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.Comments;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.CommentRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class CommentServiceTest {

    private final CommentRepository commentRepository = mock(CommentRepository.class);
    private final BoardRepository boardRepository = mock(BoardRepository.class);
    private final CommentService commentService = new CommentService(commentRepository, boardRepository, mock(MemberRepository.class),
            new BoardWriteGuard(mock(MemberRepository.class), mock(PasswordEncoder.class), mock(RedisRateLimiter.class)), mock(ReportCloser.class));

    private CommentDeleteRequestDto deleteRequest(long commentId) {
        return CommentDeleteRequestDto.builder().commentId(commentId).password("pw").build();
    }

    @Test
    void 없는_댓글_삭제는_COMMENT_NOT_FOUND() {
        given(commentRepository.findByCommentIdAndDeletedAtIsNull(1L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> commentService.softDeleteComment(deleteRequest(1L), "me@test.com"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.COMMENT_NOT_FOUND);
    }

    @Test
    void 작성자가_아니면_NOT_AUTHOR() {
        Member author = new Member("author@test.com", "hashed", "작성자", null, Role.MEMBER);
        given(commentRepository.findByCommentIdAndDeletedAtIsNull(1L))
                .willReturn(Optional.of(Comments.builder().commentId(1L).member(author).build()));

        assertThatThrownBy(() -> commentService.softDeleteComment(deleteRequest(1L), "other@test.com"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.NOT_AUTHOR);
    }

    @Test
    void 없는_게시글에_댓글_작성은_BOARD_NOT_FOUND() {
        given(boardRepository.findByBoardIdAndDeletedAtIsNull(9L)).willReturn(Optional.empty());
        CommentRequestDto request = CommentRequestDto.builder().boardId(9L).content("내용").build();

        assertThatThrownBy(() -> commentService.insertComment(request, "me@test.com"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
    }

    @Test
    void 조회자가_쓴_댓글만_mine() {
        Member me = new Member("me@test.com", "hashed", "나", null, Role.MEMBER);
        Member other = new Member("other@test.com", "hashed", "남", null, Role.MEMBER);
        given(boardRepository.findByBoardIdAndDeletedAtIsNull(1L)).willReturn(Optional.of(Board.builder().boardId(1L).build()));
        given(commentRepository.findVisible(eq(1L), any())).willReturn(new PageImpl<>(List.of(
                Comments.builder().commentId(1L).content("내 댓글").member(me).build(),
                Comments.builder().commentId(2L).content("남 댓글").member(other).build())));

        assertThat(commentService.getComments(1L, PageRequest.of(0, 10), "me@test.com").getContent())
                .extracting("mine").containsExactly(true, false);
        assertThat(commentService.getComments(1L, PageRequest.of(0, 10), null).getContent())
                .extracting("mine").containsExactly(false, false);
    }

    @Test
    void 비밀번호가_없는_소셜_회원은_비밀번호_없이_자기_댓글을_지운다() {
        Comments comment = Comments.builder().commentId(1L).board(Board.builder().boardId(1L).build())
                .member(new Member("me@test.com", "", "소셜", null, Role.MEMBER)).build();
        given(commentRepository.findByCommentIdAndDeletedAtIsNull(1L)).willReturn(Optional.of(comment));
        CommentDeleteRequestDto request = CommentDeleteRequestDto.builder().commentId(1L).build();

        assertThatThrownBy(() -> commentService.softDeleteComment(request, "other@test.com"))
                .extracting("errorCode").isEqualTo(ErrorCode.NOT_AUTHOR);
        given(commentRepository.softDelete(eq(1L), any(), eq(false))).willReturn(1);
        commentService.softDeleteComment(request, "me@test.com");
        verify(commentRepository).softDelete(eq(1L), any(), eq(false));
    }

    @Test
    void 비밀번호가_있는_회원은_틀리면_지우지_못한다() {
        Comments comment = Comments.builder().commentId(1L)
                .member(new Member("me@test.com", "hashed", "나", null, Role.MEMBER)).build();
        given(commentRepository.findByCommentIdAndDeletedAtIsNull(1L)).willReturn(Optional.of(comment));

        assertThatThrownBy(() -> commentService.softDeleteComment(deleteRequest(1L), "me@test.com"))
                .extracting("errorCode", "message").containsExactly(ErrorCode.PASSWORD_MISMATCH, "비밀번호가 일치하지 않습니다.");
        verify(commentRepository, never()).softDelete(any(), any(), anyBoolean());
    }
}
