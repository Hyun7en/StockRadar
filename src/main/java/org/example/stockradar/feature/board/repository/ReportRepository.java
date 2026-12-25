package org.example.stockradar.feature.board.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.board.entity.Report;
import org.example.stockradar.feature.board.entity.ReportReason;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/** 신고 (#265). 넣거나 처리하기 전에 글 행(댓글이면 그 글과 댓글)을 먼저 잠근다. 순서는 #107과 같다 */
public interface ReportRepository extends JpaRepository<Report, Long> {

    /** 회원이 이미 신고한 대상이면 넣지 않고 0을 돌려준다. 비회원은 memberCode가 null이라 늘 1이다 */
    @Modifying
    @Query(value = "INSERT IGNORE INTO report (board_id, comment_id, member_code, reason, detail, email, created_at) " +
            "VALUES (:boardId, :commentId, :memberCode, :reason, :detail, :email, :now)", nativeQuery = true)
    int insert(@Param("boardId") Long boardId, @Param("commentId") Long commentId, @Param("memberCode") Long memberCode,
               @Param("reason") String reason, @Param("detail") String detail, @Param("email") String email, @Param("now") LocalDateTime now);

    /** 처리할 신고. 잠그고 읽어 기다리는 동안 들어온 신고도 보인다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Report r WHERE r.boardId = :boardId AND r.resolvedAt IS NULL")
    List<Report> findOpenByBoard(@Param("boardId") Long boardId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Report r WHERE r.commentId IN :commentIds AND r.resolvedAt IS NULL")
    List<Report> findOpenByComments(@Param("commentIds") Collection<Long> commentIds);

    /**
     * 글이 지워지면 함께 안 보이게 되는 댓글의 처리할 신고.
     * 댓글과 신고를 모두 잠그고 읽어(FOR UPDATE) 글 행을 잠그기 전에 커밋된 댓글과 신고도 보인다. 순서는 댓글 → 신고 (STRAIGHT_JOIN)
     */
    @Query(value = "SELECT r.* FROM comments c STRAIGHT_JOIN report r ON r.comment_id = c.comment_id " +
            "WHERE c.board_id = :boardId AND r.resolved_at IS NULL FOR UPDATE", nativeQuery = true)
    List<Report> findOpenByCommentsOf(@Param("boardId") Long boardId);

    /** 처리하지 않은 신고를 대상마다 묶은 것. 최근에 신고된 대상부터 */
    @Query(value = "SELECT new org.example.stockradar.feature.board.repository.ReportRepository$Group(" +
            "r.boardId, r.commentId, MIN(r.createdAt), MAX(r.createdAt), COUNT(DISTINCT r.email)) " +
            "FROM Report r WHERE r.resolvedAt IS NULL GROUP BY r.boardId, r.commentId ORDER BY MAX(r.createdAt) DESC, MAX(r.reportId) DESC",
            countQuery = "SELECT COUNT(DISTINCT r.boardId) + COUNT(DISTINCT r.commentId) FROM Report r WHERE r.resolvedAt IS NULL")
    Page<Group> findOpenGroups(Pageable pageable);

    record Group(Long boardId, Long commentId, LocalDateTime firstAt, LocalDateTime lastAt, long recipientCount) {
    }

    /** 묶음에 든 신고. 이메일은 읽지 않는다 */
    @Query("SELECT new org.example.stockradar.feature.board.repository.ReportRepository$Line(r.boardId, r.commentId, r.reason, r.detail, r.createdAt) " +
            "FROM Report r WHERE r.resolvedAt IS NULL AND (r.boardId IN :boardIds OR r.commentId IN :commentIds) " +
            "ORDER BY r.createdAt DESC, r.reportId DESC")
    List<Line> findOpenLines(@Param("boardIds") Collection<Long> boardIds, @Param("commentIds") Collection<Long> commentIds);

    record Line(Long boardId, Long commentId, ReportReason reason, String detail, LocalDateTime createdAt) {
    }

    /** 신고된 글 */
    @Query("SELECT new org.example.stockradar.feature.board.repository.ReportRepository$Post(" +
            "b.boardId, CAST(NULL AS Long), b.boardTitle, bc.content, m.nickname, b.guestNickname, b.updatedAt, " +
            "(SELECT COUNT(i) FROM BoardImage i WHERE i.board = b)) " +
            "FROM Board b JOIN b.boardContent bc LEFT JOIN b.member m WHERE b.boardId IN :boardIds")
    List<Post> findBoards(@Param("boardIds") Collection<Long> boardIds);

    /** 신고된 댓글과 그 글의 제목. 댓글은 고칠 수 없어 수정 시각은 보지 않는다 */
    @Query("SELECT new org.example.stockradar.feature.board.repository.ReportRepository$Post(" +
            "b.boardId, c.commentId, b.boardTitle, c.content, m.nickname, c.guestNickname, CAST(NULL AS LocalDateTime), 0L) " +
            "FROM Comments c JOIN c.board b LEFT JOIN c.member m WHERE c.commentId IN :commentIds")
    List<Post> findComments(@Param("commentIds") Collection<Long> commentIds);

    record Post(Long boardId, Long commentId, String boardTitle, String content, String nickname, String guestNickname, LocalDateTime updatedAt, long imageCount) {
    }

    /** 탈퇴한 회원의 신고에서 회원과 이메일을 비운다 */
    @Modifying
    @Query("UPDATE Report r SET r.memberCode = NULL, r.email = NULL WHERE r.memberCode = :memberCode")
    void clearMember(@Param("memberCode") Long memberCode);
}
