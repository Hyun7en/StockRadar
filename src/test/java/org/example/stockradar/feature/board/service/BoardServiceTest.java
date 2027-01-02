package org.example.stockradar.feature.board.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.TalkedModelDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.image.BoardImageLinker;
import org.example.stockradar.feature.board.repository.BoardImageRepository;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.board.repository.BoardRepository.ModelCount;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.security.RedisRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.ArrayList;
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

class BoardServiceTest {

    private final BoardRepository boardRepository = mock(BoardRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final BoardService boardService = new BoardService(boardRepository, mock(MemberRepository.class),
            new BoardWriteGuard(mock(MemberRepository.class), passwordEncoder, mock(RedisRateLimiter.class)), mock(ReportCloser.class), mock(BoardImageLinker.class), mock(BoardImageRepository.class));

    private Board boardWrittenBy(String memberId) {
        Member author = new Member(memberId, "hashed", "작성자", null, Role.MEMBER);
        return Board.builder().boardId(1L).boardTitle("제목").member(author).build();
    }

    @Test
    void 없는_게시글_삭제는_BOARD_NOT_FOUND() {
        given(boardRepository.findByBoardIdAndDeletedAtIsNull(1L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> boardService.deleteBoard(1L, "pw", "me@test.com"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
    }

    @Test
    void 작성자가_아니면_NOT_AUTHOR() {
        given(boardRepository.findByBoardIdAndDeletedAtIsNull(1L)).willReturn(Optional.of(boardWrittenBy("author@test.com")));

        assertThatThrownBy(() -> boardService.deleteBoard(1L, "pw", "other@test.com"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.NOT_AUTHOR);
    }

    @Test
    void 많이_이야기하는_모델은_지금_추적하는_모델만_네_개다() {
        List<ModelCount> counts = new ArrayList<>(List.of(new ModelCount("gone-model", 9)));
        TrackedModel[] models = TrackedModel.values();
        for (int i = 0; i < 5; i++) {
            counts.add(new ModelCount(models[i].getSlug(), 5 - i));
        }
        given(boardRepository.countByModel(any())).willReturn(counts);

        assertThat(boardService.findTalkedModels()).extracting(TalkedModelDto::model)
                .containsExactly(models[0].getSlug(), models[1].getSlug(), models[2].getSlug(), models[3].getSlug());
        assertThat(boardService.findTalkedModels().get(0)).isEqualTo(new TalkedModelDto(models[0].getSlug(), models[0].getDisplayName(), 5));
    }

    @Test
    void 비밀번호가_틀리면_PASSWORD_MISMATCH이고_지우지_않는다() {
        given(boardRepository.findByBoardIdAndDeletedAtIsNull(1L)).willReturn(Optional.of(boardWrittenBy("me@test.com")));
        given(passwordEncoder.matches(any(), any())).willReturn(false);

        assertThatThrownBy(() -> boardService.deleteBoard(1L, "wrong", "me@test.com"))
                .extracting("errorCode", "message").containsExactly(ErrorCode.PASSWORD_MISMATCH, "비밀번호가 올바르지 않습니다.");
        verify(boardRepository, never()).softDelete(any(), any(), anyBoolean());
    }

    @Test
    void 없는_게시글_상세조회는_BOARD_NOT_FOUND() {
        given(boardRepository.findBoardResponseDtoByBoardId(1L)).willReturn(null);

        assertThatThrownBy(() -> boardService.findBoardResponseDtoByBoardId(1L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.BOARD_NOT_FOUND);
    }

    @Test
    void 비밀번호가_없는_소셜_회원은_비밀번호_없이_자기_글을_지운다() {
        Member author = new Member("me@test.com", "", "소셜", null, Role.MEMBER);
        Board board = Board.builder().boardId(1L).boardTitle("제목").member(author).build();
        given(boardRepository.findByBoardIdAndDeletedAtIsNull(1L)).willReturn(Optional.of(board));

        assertThatThrownBy(() -> boardService.deleteBoard(1L, null, "other@test.com"))
                .extracting("errorCode").isEqualTo(ErrorCode.NOT_AUTHOR);
        given(boardRepository.softDelete(eq(1L), any(), eq(false))).willReturn(1);
        boardService.deleteBoard(1L, null, "me@test.com");
        verify(boardRepository).softDelete(eq(1L), any(), eq(false));
    }
}
