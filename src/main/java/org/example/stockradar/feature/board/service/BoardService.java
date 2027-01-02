package org.example.stockradar.feature.board.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.board.dto.BoardLikeDto;
import org.example.stockradar.feature.board.dto.BoardRequestDto;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.dto.MyBoardDto;
import org.example.stockradar.feature.board.dto.TalkedModelDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.example.stockradar.feature.board.entity.BoardContent;
import org.example.stockradar.feature.board.entity.BoardImage;
import org.example.stockradar.feature.board.image.BoardImageLinker;
import org.example.stockradar.feature.board.repository.BoardImageRepository;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;


/**
 * @author Hyun7en
 */

@Slf4j
@Service
@RequiredArgsConstructor
public class BoardService {

    private final BoardRepository boardRepository;
    private final MemberRepository memberRepository;
    private final BoardWriteGuard guard;
    private final ReportCloser reportCloser;
    private final BoardImageLinker imageLinker;
    private final BoardImageRepository imageRepository;

    /** 인기글과 많이 이야기하는 모델을 고르는 기간 */
    private static final int RECENT_DAYS = 30;

    /** 최신순 목록. 조건은 null이면 보지 않는다. keyword는 제목 검색 (#255). 글마다 첫 사진의 번호를 함께 준다 (#338) */
    @Transactional(readOnly = true)
    public Page<BoardResponseDto> findBoards(BoardCategory category, String model, String keyword, Pageable pageable) {
        if (model != null && TrackedModel.fromSlug(model).isEmpty()) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, "추적하지 않는 모델입니다: " + model);
        }
        Page<BoardResponseDto> boards = boardRepository.findBoardListDto(category, model, keyword, pageable);
        Map<Long, UUID> thumbnails = boards.isEmpty() ? Map.of()
                : imageRepository.findFirstOf(boards.map(BoardResponseDto::getBoardId).getContent()).stream()
                        .collect(Collectors.toMap(image -> image.getBoard().getBoardId(), BoardImage::getImageId));
        boards.forEach(board -> board.setThumbnail(thumbnails.get(board.getBoardId())));
        return boards;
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
                .category(boardRequestDto.getCategory())
                .model(toSlug(boardRequestDto.getModel()))
                .member(member)
                .build();

        // BoardContent 엔터티 생성 (빌더 사용) 및 연관관계 설정
        BoardContent boardContent = BoardContent.builder()
                .content(boardRequestDto.getContent())
                .build();
        board.addBoardContent(boardContent);  // 양쪽 연관관계를 설정하는 편의 메서드

        // Cascade 설정 덕분에 board와 연관된 boardContent가 함께 저장됨
        board = boardRepository.save(board);
        imageLinker.link(board, boardRequestDto.getImageIds());
        return board;
    }

    /**
     * 비회원 글 등록 (#215). 로그인하지 않은 사람이 닉네임·비밀번호를 넣었을 때만 부른다.
     * ip는 관리자만 보고 3개월 뒤 지운다 (ADR 0023)
     */
    @Transactional(rollbackFor = Exception.class)
    public Board saveGuestBoard(BoardRequestDto request, String ip) {
        String model = toSlug(request.getModel()); // 거절할 글로 횟수 제한을 쓰지 않게 먼저 본다
        imageLinker.rejectForGuest(request.getImageIds());
        String passwordHash = guard.admitGuestPost(request.getGuestNickname(), request.getGuestPassword(), ip,
                request.getBoardTitle(), request.getContent());
        Board board = Board.builder()
                .boardTitle(request.getBoardTitle())
                .category(request.getCategory())
                .model(model)
                .guestNickname(request.getGuestNickname())
                .guestPassword(passwordHash)
                .guestIp(ip)
                .build();
        board.addBoardContent(BoardContent.builder().content(request.getContent()).build());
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
        dto.setImages(imageRepository.findByBoardId(boardId));
        return dto;
    }

    /** 인기글 (#257): 최근 30일에 쓴 글 중 추천이 많은 순으로 5개 */
    @Transactional(readOnly = true)
    public List<BoardResponseDto> findPopular() {
        return boardRepository.findPopular(LocalDateTime.now().minusDays(RECENT_DAYS), Limit.of(5));
    }

    /** 많이 이야기하는 모델 (#338): 최근 30일에 쓴 글이 많은 순으로 4개. 추적을 그만둔 모델은 글 화면에서도 보이지 않으므로 뺀다 */
    @Transactional(readOnly = true)
    public List<TalkedModelDto> findTalkedModels() {
        return boardRepository.countByModel(LocalDateTime.now().minusDays(RECENT_DAYS)).stream()
                .flatMap(count -> TrackedModel.fromSlug(count.model()).stream()
                        .map(model -> new TalkedModelDto(model.getSlug(), model.getDisplayName(), count.boardCount())))
                .limit(4)
                .toList();
    }

    /** 내가 쓴 글, 최신순 (#263) */
    @Transactional(readOnly = true)
    public Page<MyBoardDto> findMyBoards(String memberId, Pageable pageable) {
        return boardRepository.findMine(memberId, pageable);
    }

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

    /**
     * 게시글 수정 처리. memberId: 로그인한 회원, 비로그인은 null.
     * 비회원 글은 로그인과 관계없이 글 비밀번호(guestPassword)로만 고친다 (#215).
     * READ COMMITTED인 이유는 BoardImageLinker.link에 있다 (#275)
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Board updateBoard(Long boardId, BoardRequestDto boardRequestDto, String memberId) {
        Board board = boardRepository.findByBoardIdAndDeletedAtIsNull(boardId) // 지운 글은 없는 것으로 본다 (#118)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
        if (board.isGuest()) {
            if (!guard.matchesGuest("BOARD:" + boardId, boardRequestDto.getGuestPassword(), board.getGuestPassword())) {
                throw new BusinessException(ErrorCode.PASSWORD_MISMATCH, "비밀번호가 올바르지 않습니다.");
            }
            guard.rejectLinks(boardRequestDto.getBoardTitle(), boardRequestDto.getContent());
            imageLinker.rejectForGuest(boardRequestDto.getImageIds());
        } else {
            checkOwner(board, memberId);
            guard.confirmEdit(board.getMember(), boardRequestDto.getAccountPassword());
        }

        // Board 엔터티의 도메인 메서드를 통해 제목,말머리,모델 업데이트. 모델은 null이면 연결을 푼다
        board.updateBoard(boardRequestDto.getBoardTitle(), boardRequestDto.getCategory(), toSlug(boardRequestDto.getModel()));
        // BoardContent 업데이트: 엔터티 내 도메인 메서드 updateContent() 사용
        if (board.getBoardContent() != null) {
            board.getBoardContent().updateContent(boardRequestDto.getContent());
        }
        board = boardRepository.save(board);
        if (!board.isGuest()) {
            imageLinker.link(board, boardRequestDto.getImageIds());
        }
        return board;
    }

    /**
     * 게시글 삭제 처리.
     * 비회원 글은 글 비밀번호로, 회원 글은 작성자의 계정 비밀번호로 확인한다 (#215, #216)
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteBoard(Long boardId, String password, String memberId) {
        Board board = boardRepository.findByBoardIdAndDeletedAtIsNull(boardId) // 지운 글은 없는 것으로 본다 (#118)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
        if (!matchesPassword(board, password, memberId)) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH, "비밀번호가 올바르지 않습니다.");
        }

        softDelete(boardId, false);
    }

    /**
     * 비밀번호가 맞는지만 본다 (#261). 화면이 고치거나 지우기 전에 부른다.
     * 틀린 횟수는 수정·삭제와 함께 세고, 수정과 삭제는 비밀번호를 다시 확인한다
     */
    @Transactional(readOnly = true)
    public boolean checkPassword(Long boardId, String password, String memberId) {
        Board board = boardRepository.findByBoardIdAndDeletedAtIsNull(boardId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_NOT_FOUND));
        return matchesPassword(board, password, memberId);
    }

    private boolean matchesPassword(Board board, String password, String memberId) {
        if (board.isGuest()) {
            return guard.matchesGuest("BOARD:" + board.getBoardId(), password, board.getGuestPassword());
        }
        checkOwner(board, memberId);
        // 소셜 로그인으로만 가입해 비밀번호가 없는 회원은 건너뛴다 (#168)
        return guard.matchesMember(board.getMember(), password);
    }

    /** 관리자 삭제 (#205): 작성자와 비밀번호를 보지 않고 지운다. 작성자가 지운 글과 같이 3개월 뒤 완전히 지워진다 */
    @Transactional(rollbackFor = Exception.class)
    public void deleteBoardByAdmin(Long boardId) {
        softDelete(boardId, true);
        log.info("관리자가 게시글 삭제: boardId={}", boardId);
    }

    /** 실제로 지우지 않고 지운 때만 적는다. 그사이 다른 요청이 먼저 지웠으면 예외 */
    private void softDelete(Long boardId, boolean byAdmin) {
        if (boardRepository.softDelete(boardId, LocalDateTime.now(), byAdmin) == 0) {
            throw new BusinessException(ErrorCode.BOARD_NOT_FOUND);
        }
        reportCloser.boardDeleted(boardId);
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

    /** 쓸 때만 추적 모델인지 확인한다. 이미 저장된 값은 나중에 추적 모델에서 빠져도 그대로 읽는다 (#255) */
    private static String toSlug(String model) {
        if (model == null) {
            return null;
        }
        return TrackedModel.fromSlug(model).map(TrackedModel::getSlug)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT, "추적하지 않는 모델입니다."));
    }

    // 회원 글은 작성자 본인만 수정/삭제 가능. 비로그인이면 401 (세션을 확인하지 못한 경우는 컨트롤러가 503으로 먼저 막는다)
    private void checkOwner(Board board, String memberId) {
        if (memberId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "로그인 해주세요.");
        }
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

        if (!boardsToDelete.isEmpty()) {
            boardRepository.deleteReplies(boardsToDelete);
            boardRepository.deleteAll(boardsToDelete);
        }

        log.info("Deleted old soft deleted boards");
    }
}
