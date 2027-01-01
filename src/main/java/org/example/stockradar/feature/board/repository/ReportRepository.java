package org.example.stockradar.feature.board.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.board.entity.Report;
import org.example.stockradar.feature.board.entity.ReportReason;
import org.example.stockradar.feature.board.entity.ReportResult;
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

    String COUNT_OPEN_TARGETS = "SELECT COUNT(DISTINCT r.boardId) + COUNT(DISTINCT r.commentId) FROM Report r WHERE r.resolvedAt IS NULL";

    /** 처리하지 않은 신고를 대상마다 묶은 것. 최근에 신고된 대상부터 */
    @Query(value = "SELECT new org.example.stockradar.feature.board.repository.ReportRepository$Group(" +
            "r.boardId, r.commentId, COUNT(DISTINCT r.email)) " +
            "FROM Report r WHERE r.resolvedAt IS NULL GROUP BY r.boardId, r.commentId ORDER BY MAX(r.createdAt) DESC, MAX(r.reportId) DESC",
            countQuery = COUNT_OPEN_TARGETS)
    Page<Group> findOpenGroups(Pageable pageable);

    /** 처리할 신고가 있는 글과 댓글의 수 */
    @Query(COUNT_OPEN_TARGETS)
    long countOpenTargets();

    /** 처리한 신고(#352)와 관리자가 지워 둔 글과 댓글(#353). 신고하지 않고 지운 것도 나온다 */
    String HANDLED = "FROM (SELECT board_id, comment_id, resolved_at AS handled_at FROM report WHERE resolved_at IS NOT NULL " +
            "UNION ALL SELECT board_id, NULL, deleted_at FROM board WHERE deleted_at IS NOT NULL AND deleted_by_admin " +
            "UNION ALL SELECT NULL, comment_id, deleted_at FROM comments WHERE deleted_by_admin) h";

    /** 위를 대상마다 한 줄로 묶은 것. 마지막으로 처리했거나 지운 때가 최근인 대상부터 */
    @Query(nativeQuery = true,
            value = "SELECT board_id AS boardId, comment_id AS commentId " + HANDLED +
                    " GROUP BY board_id, comment_id ORDER BY MAX(handled_at) DESC, board_id DESC, comment_id DESC",
            countQuery = "SELECT COUNT(DISTINCT board_id) + COUNT(DISTINCT comment_id) " + HANDLED)
    Page<HandledTarget> findHandledTargets(Pageable pageable);

    /** 둘 중 하나만 있다 */
    interface HandledTarget {
        Long getBoardId();

        Long getCommentId();
    }

    /** recipientCount: 처리하면 결과를 메일로 받을 사람 수 */
    record Group(Long boardId, Long commentId, long recipientCount) {
    }

    /** 대상의 신고 모두. 처리한 것(resolvedAt이 있는 것)도 나온다. 이메일은 읽지 않는다 */
    @Query("SELECT new org.example.stockradar.feature.board.repository.ReportRepository$Line(" +
            "r.boardId, r.commentId, r.reason, r.detail, r.createdAt, r.resolvedAt, r.result) " +
            "FROM Report r WHERE r.boardId IN :boardIds OR r.commentId IN :commentIds " +
            "ORDER BY r.createdAt DESC, r.reportId DESC")
    List<Line> findLines(@Param("boardIds") Collection<Long> boardIds, @Param("commentIds") Collection<Long> commentIds);

    record Line(Long boardId, Long commentId, ReportReason reason, String detail, LocalDateTime createdAt, LocalDateTime resolvedAt, ReportResult result) {
    }

    /** 신고된 글. 지운 것도 나온다 */
    @Query("SELECT new org.example.stockradar.feature.board.repository.ReportRepository$Post(" +
            "b.boardId, CAST(NULL AS Long), b.boardTitle, bc.content, m.nickname, b.guestNickname, b.updatedAt, " +
            "(SELECT COUNT(i) FROM BoardImage i WHERE i.board = b), b.deletedAt, b.deletedByAdmin, b.deletedAt) " +
            "FROM Board b JOIN b.boardContent bc LEFT JOIN b.member m WHERE b.boardId IN :boardIds")
    List<Post> findBoards(@Param("boardIds") Collection<Long> boardIds);

    /** 신고된 댓글과 그 글의 제목. 지운 것도 나온다 */
    @Query("SELECT new org.example.stockradar.feature.board.repository.ReportRepository$Post(" +
            "b.boardId, c.commentId, b.boardTitle, c.content, m.nickname, c.guestNickname, c.updatedAt, 0L, c.deletedAt, c.deletedByAdmin, b.deletedAt) " +
            "FROM Comments c JOIN c.board b LEFT JOIN c.member m WHERE c.commentId IN :commentIds")
    List<Post> findComments(@Param("commentIds") Collection<Long> commentIds);

    record Post(Long boardId, Long commentId, String boardTitle, String content, String nickname, String guestNickname, LocalDateTime updatedAt, long imageCount,
                LocalDateTime deletedAt, boolean deletedByAdmin, LocalDateTime boardDeletedAt) {
    }

    /** 탈퇴한 회원의 신고에서 회원과 이메일을 비운다 */
    @Modifying
    @Query("UPDATE Report r SET r.memberCode = NULL, r.email = NULL WHERE r.memberCode = :memberCode")
    void clearMember(@Param("memberCode") Long memberCode);
}
