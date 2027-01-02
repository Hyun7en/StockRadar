package org.example.stockradar.feature.board.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 남의 글을 지우고(#205) 되살리고(#353) 비회원 작성 IP를 본다(#215) */
@Slf4j
@Service
@RequiredArgsConstructor
public class BoardAdminService {

    private final BoardRepository boardRepository;
    private final BoardService boardService;

    /** 관리자 삭제 (#205): 작성자와 비밀번호를 보지 않고 지운다. 작성자가 지운 글과 같이 3개월 뒤 완전히 지워진다 */
    @Transactional(rollbackFor = Exception.class)
    public void deleteBoardByAdmin(Long boardId) {
        boardService.softDelete(boardId, true);
        log.info("관리자가 게시글 삭제: boardId={}", boardId);
    }

    /** 관리자가 지운 글을 되살린다 (#353). 글과 함께 안 보이던 댓글과 사진도 다시 보인다. 신고 기록은 그대로 둔다 */
    @Transactional(rollbackFor = Exception.class)
    public void restoreBoardByAdmin(Long boardId) {
        if (boardRepository.restore(boardId) == 0) {
            throw new BusinessException(boardRepository.existsById(boardId) ? ErrorCode.NOT_RESTORABLE : ErrorCode.BOARD_NOT_FOUND);
        }
        log.info("관리자가 게시글 되살림: boardId={}", boardId);
    }

    /** 관리자용 작성 IP (#215). 지운 글도 본다. 회원 글이거나 3개월이 지나 지웠으면 null */
    @Transactional(readOnly = true)
    public String findGuestIp(Long boardId) {
        return boardRepository.findById(boardId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND))
                .getGuestIp();
    }
}
