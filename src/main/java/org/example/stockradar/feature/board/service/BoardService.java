package org.example.stockradar.feature.board.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.BoardContent;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;


/**
 * @author Hyun7en
 */

@Slf4j
@Service
@RequiredArgsConstructor
public class BoardService {

    private final BoardRepository boardRepository;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    /**
     * 게시글 목록 조회 (DTO 프로젝션 사용)
     */
    public Page<BoardResponseDto> findBoardListDto(Pageable pageable) {
        return boardRepository.findBoardListDto(pageable);
    }

    /**
     * 게시글 등록 처리
     */
    @Transactional(rollbackFor = Exception.class)
    public Board saveBoard(BoardRequestDto boardRequestDto,String memberId) {

        // 전달받은 memberId를 이용해 Member 엔터티 조회
        Member member = memberRepository.findByMemberId(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }

        // Board 엔터티 생성 (빌더 사용)
        Board board = Board.builder()
                .boardTitle(boardRequestDto.getBoardTitle())
                .member(member)
                .build();

        // BoardContent 엔터티 생성 (빌더 사용) 및 연관관계 설정
        BoardContent boardContent = BoardContent.builder()
                .content(boardRequestDto.getContent())
                .build();
        board.addBoardContent(boardContent);  // 양쪽 연관관계를 설정하는 편의 메서드

        // Cascade 설정 덕분에 board와 연관된 boardContent가 함께 저장됨
        return boardRepository.save(board);
    }

    /**
     * 게시글 상세 조회 (DTO 프로젝션 사용). 조회수를 올린 뒤 읽어서 응답에 이번 조회가 반영된다 (#101)
     */
    @Transactional(rollbackFor = Exception.class)
    public BoardResponseDto findBoardResponseDtoByBoardId(Long boardId) {
        // 없거나 지운 글이면 0행
        if (boardRepository.incrementViewCount(boardId) == 0) {
            throw new BusinessException(ErrorCode.BOARD_NOT_FOUND);
        }
        return findBoard(boardId);
    }

    /** 조회수를 올리지 않는 상세 조회 (수정 후 응답용) */
    @Transactional(readOnly = true)
    public BoardResponseDto findBoard(Long boardId) {
        BoardResponseDto dto = boardRepository.findBoardResponseDtoByBoardId(boardId);
        if (dto == null) {
            throw new BusinessException(ErrorCode.BOARD_NOT_FOUND);
        }
        return dto;
    }

    /**
     * 게시글 수정 처리
     */
    @Transactional(rollbackFor = Exception.class)
    public Board updateBoard(Long boardId, BoardRequestDto boardRequestDto, String memberId) {
        Board board = boardRepository.findByBoardIdAndDeletedAtIsNull(boardId) // 지운 글은 없는 것으로 본다 (#118)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
        checkOwner(board, memberId);

        // Board 엔터티의 도메인 메서드를 통해 제목,내용 업데이트 (필요에 따라 추가 업데이트 로직 작성)
        board.updateBoard(boardRequestDto.getBoardTitle());
        // BoardContent 업데이트: 엔터티 내 도메인 메서드 updateContent() 사용
        if (board.getBoardContent() != null) {
            board.getBoardContent().updateContent(boardRequestDto.getContent());
        }
        board = boardRepository.save(board);
        return board;
    }

    /**
     * 게시글 삭제 처리
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteBoard(Long boardId, String password, String memberId) {
        Board board = boardRepository.findByBoardIdAndDeletedAtIsNull(boardId) // 지운 글은 없는 것으로 본다 (#118)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
        checkOwner(board, memberId);
        Member member = board.getMember();

        // 비밀번호 검증 (소셜 로그인으로만 가입해 비밀번호가 없는 회원은 건너뛴다, #168)
        if (member.hasPassword() && !passwordEncoder.matches(password, member.getMemberPw())) {
            return false;
        }

        // 실제 삭제 대신 `deletedAt` 업데이트 (소프트 딜리트)
        board.softDelete();
        boardRepository.save(board); // 변경 사항 저장

        return true;
    }

    /** 관리자 삭제 (#205): 작성자와 비밀번호를 보지 않고 지운다. 작성자가 지운 글과 같이 3개월 뒤 완전히 지워진다 */
    @Transactional(rollbackFor = Exception.class)
    public void deleteBoardByAdmin(Long boardId) {
        Board board = boardRepository.findByBoardIdAndDeletedAtIsNull(boardId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
        board.softDelete();
        log.info("관리자가 게시글 삭제: boardId={}", boardId);
    }

    // 작성자 본인만 수정/삭제 가능
    private void checkOwner(Board board, String memberId) {
        if (board.getMember() == null || !board.getMember().getMemberId().equals(memberId)) {
            throw new BusinessException(ErrorCode.NOT_AUTHOR);
        }
    }

    /**
     * 매일 새벽 2시에 3개월 지난 게시글 완전 삭제 => 정책에 공지하기
     */
    @Scheduled(cron = "0 0 2 * * ?")  // 매일 새벽 2시 실행
    @Transactional(rollbackFor = Exception.class)
    public void deleteOldSoftDeletedBoards() {
        LocalDateTime threeMonthsAgo = LocalDateTime.now().minusMonths(3);

        // 3개월 이상 지난 Soft Deleted 게시글 조회
        List<Board> boardsToDelete = boardRepository.findAllByDeletedAtBefore(threeMonthsAgo);

        boardRepository.deleteAll(boardsToDelete);

        log.info("Deleted old soft deleted boards");
    }

    /**
     * 게시글 제목 검색 (DTO 프로젝션 사용)
     */
    public Page<BoardResponseDto> searchBoards(String keyword, Pageable pageable) {
        return boardRepository.findBoardListDtoByKeyword(keyword, pageable);
    }
}
