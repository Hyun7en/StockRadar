package org.example.stockradar.feature.board.service;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardLikeDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** 글 추천 (#257) */
@Service
@RequiredArgsConstructor
public class BoardLikeService {

    private final BoardRepository boardRepository;
    private final MemberRepository memberRepository;

    /** memberId: 로그인한 회원, 비로그인은 null */
    @Transactional(readOnly = true)
    public boolean isLiked(Long boardId, String memberId) {
        return memberId != null && boardRepository.countLike(boardId, memberId) > 0;
    }

    /** 추천 (#257). 이미 추천했으면 그대로 두고 성공으로 답한다 */
    @Transactional(rollbackFor = Exception.class)
    public BoardLikeDto like(Long boardId, String memberId) {
        return changeLike(boardId, memberId, true);
    }

    /** 추천 취소 (#257). 추천하지 않았으면 그대로 두고 성공으로 답한다 */
    @Transactional(rollbackFor = Exception.class)
    public BoardLikeDto unlike(Long boardId, String memberId) {
        return changeLike(boardId, memberId, false);
    }

    /**
     * 추천 수는 실제로 넣거나 지운 줄 수만큼만 바꾼다. 이미 추천했는지 조회해서 정하면,
     * 동시에 온 요청이 앞 요청의 커밋 전 모습을 보고(REPEATABLE READ) 두 번 셀 수 있다
     */
    private BoardLikeDto changeLike(Long boardId, String memberId, boolean like) {
        Board board = boardRepository.findForLike(boardId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
        Member member = memberRepository.findByMemberId(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        Long memberCode = member.getMemberCode();
        if (like && board.getMember() != null && board.getMember().getMemberCode().equals(memberCode)) {
            throw new BusinessException(ErrorCode.OWN_BOARD_LIKE);
        }

        int delta = like ? boardRepository.insertLike(boardId, memberCode, LocalDateTime.now())
                : -boardRepository.deleteLike(boardId, memberCode);
        if (delta != 0) {
            boardRepository.addLikeCount(boardId, delta);
        }
        return new BoardLikeDto(board.getLikeCount() + delta, like);
    }
}
