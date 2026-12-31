package org.example.stockradar.feature.board.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.dto.MyBoardDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * @author Hyun7en
 */
public interface BoardRepository extends JpaRepository<Board, Long> {
    /** 지운 글은 없는 것으로 본다 (#112) */
    Optional<Board> findByBoardIdAndDeletedAtIsNull(Long boardId);

    // 목록과 상세 모두 탈퇴한 회원의 글(member가 NULL)도 나오도록 LEFT JOIN 한다 (#167)
    /**
     * 최신순 목록. 조건은 null이면 보지 않는다 (#255). 개수는 내용·회원을 붙이지 않고 센다 (#154).
     * 검색은 LIKE로 한다: ngram FULLTEXT는 흔한 단어에서 더 느리고 한 글자 검색이 안 된다 (#154)
     */
    @Query(value = "SELECT new org.example.stockradar.feature.board.dto.BoardResponseDto(" +
            "b.boardId, b.boardTitle, bc.content, b.category, b.model, b.viewCount, b.commentCount, b.likeCount, b.createdAt, b.updatedAt, " +
            "m.memberCode, m.memberId, m.nickname, b.guestNickname) " +
            "FROM Board b " +
            "JOIN b.boardContent bc " +
            "LEFT JOIN b.member m " +
            LIST_CONDITION +
            "ORDER BY b.createdAt DESC",
            countQuery = "SELECT COUNT(b) FROM Board b " + LIST_CONDITION)
    Page<BoardResponseDto> findBoardListDto(@Param("category") BoardCategory category, @Param("model") String model,
                                            @Param("keyword") String keyword, Pageable pageable);

    // idx_board_list의 컬럼만 쓴다. 조건을 더하면 인덱스도 함께 본다 (V11)
    String LIST_CONDITION = "WHERE b.deletedAt IS NULL " +
            "AND (:category IS NULL OR b.category = :category) " +
            "AND (:model IS NULL OR b.model = :model) " +
            "AND (:keyword IS NULL OR b.boardTitle LIKE CONCAT('%', :keyword, '%')) ";

    // 상세 조회: boardId를 기반으로 BoardResponseDto 반환 (Board, BoardContent, Member join)
    @Query("SELECT new org.example.stockradar.feature.board.dto.BoardResponseDto(" +
            "b.boardId, b.boardTitle, bc.content, b.category, b.model, b.viewCount, b.commentCount, b.likeCount, b.createdAt, b.updatedAt, " +
            "m.memberCode, m.memberId, m.nickname, b.guestNickname) " +
            "FROM Board b " +
            "JOIN b.boardContent bc " +
            "LEFT JOIN b.member m " +
            "WHERE b.boardId = :boardId " +
            "AND b.deletedAt IS NULL")
    BoardResponseDto findBoardResponseDtoByBoardId(@Param("boardId") Long boardId);

    /** 인기글 (#257): since 뒤에 쓴 글 중 추천이 있는 것을 추천이 많은 순, 같으면 최신순으로 */
    @Query("SELECT new org.example.stockradar.feature.board.dto.BoardResponseDto(" +
            "b.boardId, b.boardTitle, bc.content, b.category, b.model, b.viewCount, b.commentCount, b.likeCount, b.createdAt, b.updatedAt, " +
            "m.memberCode, m.memberId, m.nickname, b.guestNickname) " +
            "FROM Board b " +
            "JOIN b.boardContent bc " +
            "LEFT JOIN b.member m " +
            "WHERE b.deletedAt IS NULL AND b.createdAt >= :since AND b.likeCount > 0 " +
            "ORDER BY b.likeCount DESC, b.createdAt DESC")
    List<BoardResponseDto> findPopular(@Param("since") LocalDateTime since, Limit limit);

    /** since 뒤에 쓴 글이 많은 모델부터 (#338). 수가 같으면 최근에 쓴 것부터. 추적을 그만둔 모델도 들어 있다 */
    @Query("SELECT new org.example.stockradar.feature.board.repository.BoardRepository$ModelCount(b.model, COUNT(b)) " +
            "FROM Board b WHERE b.deletedAt IS NULL AND b.createdAt >= :since AND b.model IS NOT NULL " +
            "GROUP BY b.model ORDER BY COUNT(b) DESC, MAX(b.createdAt) DESC, b.model")
    List<ModelCount> countByModel(@Param("since") LocalDateTime since);

    record ModelCount(String model, long boardCount) {
    }

    /** 내가 쓴 글 (#263) */
    @Query("SELECT new org.example.stockradar.feature.board.dto.MyBoardDto(" +
            "b.boardId, b.boardTitle, b.category, b.createdAt, b.likeCount, b.commentCount) " +
            "FROM Board b WHERE b.member.memberId = :memberId AND b.deletedAt IS NULL " +
            "ORDER BY b.createdAt DESC, b.boardId DESC")
    Page<MyBoardDto> findMine(@Param("memberId") String memberId, Pageable pageable);

    /**
     * 조회수 +1 (#101). DB에서 원자적으로 올려 동시 조회에도 유실이 없고,
     * 엔티티 @PreUpdate를 거치지 않아 조회만으로 updatedAt(수정 시각)이 바뀌지 않는다
     */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Board b SET b.viewCount = b.viewCount + 1 WHERE b.boardId = :boardId AND b.deletedAt IS NULL")
    int incrementViewCount(@Param("boardId") Long boardId);

    /**
     * 댓글 수 +1 (#107). 조회수와 같은 이유로 DB에서 원자적으로 올리고 @PreUpdate(updatedAt)를 거치지 않는다.
     * 게시글 행에 배타 락을 먼저 잡으므로, 댓글 INSERT(FK 확인 공유 락)보다 먼저 호출해야 동시 작성 시 데드락이 나지 않는다
     */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Board b SET b.commentCount = b.commentCount + 1 WHERE b.boardId = :boardId")
    int incrementCommentCount(@Param("boardId") Long boardId);

    /** 댓글 수 −1 (#107). 0 아래로는 내리지 않는다. 댓글을 지우기 전에 불러 글 행을 먼저 잠근다 (#259) */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Board b SET b.commentCount = b.commentCount - 1 WHERE b.boardId = :boardId AND b.commentCount > 0")
    int decrementCommentCount(@Param("boardId") Long boardId);

    /** 글 행을 잠그고 읽는다. 추천을 넣고 지우기 전에 불러, 같은 글의 추천이 차례로 처리되게 한다 (#257, 순서는 #107과 같다) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Board b WHERE b.boardId = :boardId AND b.deletedAt IS NULL")
    Optional<Board> findForLike(@Param("boardId") Long boardId);

    /** 글 행만 잠근다. 사진을 붙이고 떼는 일이 글마다 차례로 처리되게 한다 (#275) */
    @Query(value = "SELECT board_id FROM board WHERE board_id = :boardId FOR UPDATE", nativeQuery = true)
    Long lockRow(@Param("boardId") Long boardId);

    /**
     * 이미 지운 글이면 0 (#353). 동시에 지워도 먼저 지운 쪽만 1을 받아, 누가 지웠는지가 뒤에 온 요청으로 바뀌지 않는다.
     * 글 행을 잠그므로 이 뒤로는 신고와 댓글이 들어오지 못한다
     */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Board b SET b.deletedAt = :now, b.deletedByAdmin = :byAdmin WHERE b.boardId = :boardId AND b.deletedAt IS NULL")
    int softDelete(@Param("boardId") Long boardId, @Param("now") LocalDateTime now, @Param("byAdmin") boolean byAdmin);

    /** 관리자가 지운 글을 되살린다 (#353). 쓴 사람이 지웠거나 이미 되살렸으면 0. 수정 시각은 바뀌지 않는다 */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Board b SET b.deletedAt = NULL, b.deletedByAdmin = FALSE WHERE b.boardId = :boardId AND b.deletedByAdmin = TRUE")
    int restore(@Param("boardId") Long boardId);

    /** 이미 추천했으면 넣지 않고 0을 돌려준다. 추천 수는 이 줄 수만큼만 바꾼다 (#257) */
    @Modifying
    @Query(value = "INSERT IGNORE INTO board_like (board_id, member_code, created_at) VALUES (:boardId, :memberCode, :now)", nativeQuery = true)
    int insertLike(@Param("boardId") Long boardId, @Param("memberCode") Long memberCode, @Param("now") LocalDateTime now);

    /** 추천하지 않았으면 0 */
    @Modifying
    @Query(value = "DELETE FROM board_like WHERE board_id = :boardId AND member_code = :memberCode", nativeQuery = true)
    int deleteLike(@Param("boardId") Long boardId, @Param("memberCode") Long memberCode);

    @Modifying(clearAutomatically = true)
    @Query("UPDATE Board b SET b.likeCount = b.likeCount + :delta WHERE b.boardId = :boardId")
    void addLikeCount(@Param("boardId") Long boardId, @Param("delta") int delta);

    @Query(value = "SELECT COUNT(*) FROM board_like l JOIN member m ON m.member_code = l.member_code " +
            "WHERE l.board_id = :boardId AND m.member_id = :memberId", nativeQuery = true)
    long countLike(@Param("boardId") Long boardId, @Param("memberId") String memberId);

    /** 탈퇴 1: 추천한 글을 먼저 잠근다. 추천과 같은 순서(글 → 추천)라 서로 기다리다 멈추지 않는다 (#257) */
    @Query(value = "SELECT b.board_id FROM board b " +
            "WHERE b.board_id IN (SELECT l.board_id FROM board_like l WHERE l.member_code = :memberCode) " +
            "ORDER BY b.board_id FOR UPDATE", nativeQuery = true)
    List<Long> lockLikedBoards(@Param("memberCode") Long memberCode);

    /** 탈퇴 2: 추천한 글의 추천 수를 줄인다 */
    @Modifying
    @Query(value = "UPDATE board b JOIN board_like l ON l.board_id = b.board_id " +
            "SET b.like_count = b.like_count - 1 WHERE l.member_code = :memberCode", nativeQuery = true)
    void decrementLikeCounts(@Param("memberCode") Long memberCode);

    /** 탈퇴 3: 추천을 지운다 */
    @Modifying
    @Query(value = "DELETE FROM board_like WHERE member_code = :memberCode", nativeQuery = true)
    void deleteLikes(@Param("memberCode") Long memberCode);

    /** 3개월마다 삭제할 게시물 찾기. 잠그고 읽어, 지우는 사이에 되살린 글이 지워지지 않는다 (#353) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Board b WHERE b.deletedAt IS NOT NULL AND b.deletedAt <= :threeMonthsAgo")
    List<Board> findAllByDeletedAtBefore(LocalDateTime threeMonthsAgo);

    /** 글을 완전히 지우기 전에 답글부터 지운다 (#259). 댓글을 먼저 지우면 그 댓글을 가리키는 답글의 외래 키에 걸린다 */
    @Modifying
    @Query("DELETE FROM Comments c WHERE c.parentId IS NOT NULL AND c.board IN :boards")
    void deleteReplies(@Param("boards") List<Board> boards);

    /**
     * 작성 3개월이 지난 비회원 글의 IP를 지운다 (#215, ADR 0023). 지운 글도 포함한다.
     * 쿼리로 바꿔 수정 시각(updatedAt)이 찍히지 않는다
     */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Board b SET b.guestIp = NULL WHERE b.guestIp IS NOT NULL AND b.createdAt < :before")
    int clearGuestIpBefore(@Param("before") LocalDateTime before);

    /** 탈퇴한 회원의 글을 작성자 없이 남긴다 (#167) */
    @Modifying
    @Query("UPDATE Board b SET b.member = NULL WHERE b.member.memberCode = :memberCode")
    void clearMember(@Param("memberCode") Long memberCode);
}
