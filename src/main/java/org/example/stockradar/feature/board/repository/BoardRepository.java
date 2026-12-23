package org.example.stockradar.feature.board.repository;

import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.entity.Board;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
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


    // 목록·상세·검색 모두 탈퇴한 회원의 글(member가 NULL)도 나오도록 LEFT JOIN 한다 (#167)
    // 목록 조회: 모든 Board를 DTO로 반환 (목록 페이지용). 개수는 내용·회원을 붙이지 않고 센다 (#154)
    @Query(value = "SELECT new org.example.stockradar.feature.board.dto.BoardResponseDto(" +
            "b.boardId, b.boardTitle, bc.content, b.viewCount, b.commentCount, b.createdAt, b.updatedAt, m.memberCode, m.memberId, m.nickname, b.guestNickname) " +
            "FROM Board b " +
            "JOIN b.boardContent bc " +
            "LEFT JOIN b.member m " +
            "WHERE b.deletedAt IS NULL " +
            "ORDER BY b.createdAt DESC",
            countQuery = "SELECT COUNT(b) FROM Board b WHERE b.deletedAt IS NULL")
    Page<BoardResponseDto> findBoardListDto(Pageable pageable);

    // 상세 조회: boardId를 기반으로 BoardResponseDto 반환 (Board, BoardContent, Member join)
    @Query("SELECT new org.example.stockradar.feature.board.dto.BoardResponseDto(" +
            "b.boardId, b.boardTitle, bc.content, b.viewCount, b.commentCount, b.createdAt, b.updatedAt, m.memberCode, m.memberId, m.nickname, b.guestNickname) " +
            "FROM Board b " +
            "JOIN b.boardContent bc " +
            "LEFT JOIN b.member m " +
            "WHERE b.boardId = :boardId " +
            "AND b.deletedAt IS NULL")
    BoardResponseDto findBoardResponseDtoByBoardId(@Param("boardId") Long boardId);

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

    /**
     * 댓글 수 −1 (#107). 0 아래로는 내리지 않는다.
     * 앞서 바꾼 댓글(softDelete)을 먼저 flush한다. 안 하면 clear로 그 변경이 버려진다 (#116)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Board b SET b.commentCount = b.commentCount - 1 WHERE b.boardId = :boardId AND b.commentCount > 0")
    int decrementCommentCount(@Param("boardId") Long boardId);

    // 검색: 제목에 keyword가 포함된 결과를 DTO로 반환.
    // ngram FULLTEXT는 흔한 단어에서 LIKE보다 느리고 한 글자 검색이 안 되어 쓰지 않는다 (#154)
    @Query(value = "SELECT new org.example.stockradar.feature.board.dto.BoardResponseDto(" +
            "b.boardId, b.boardTitle, bc.content, b.viewCount, b.commentCount, b.createdAt, b.updatedAt, m.memberCode, m.memberId, m.nickname, b.guestNickname) " +
            "FROM Board b " +
            "JOIN b.boardContent bc " +
            "LEFT JOIN b.member m " +
            "WHERE b.boardTitle LIKE %:keyword% " +
            "AND b.deletedAt IS NULL " +
            "ORDER BY b.createdAt DESC",
            countQuery = "SELECT COUNT(b) FROM Board b WHERE b.boardTitle LIKE %:keyword% AND b.deletedAt IS NULL")
    Page<BoardResponseDto> findBoardListDtoByKeyword(@Param("keyword") String keyword, Pageable pageable);

    // 3개월마다 삭제할 게시물 찾기
    @Query("SELECT b FROM Board b WHERE b.deletedAt IS NOT NULL AND b.deletedAt <= :threeMonthsAgo")
    List<Board> findAllByDeletedAtBefore(LocalDateTime threeMonthsAgo);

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
