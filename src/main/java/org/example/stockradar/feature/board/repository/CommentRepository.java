package org.example.stockradar.feature.board.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.board.dto.MyCommentDto;
import org.example.stockradar.feature.board.entity.Comments;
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
public interface CommentRepository extends JpaRepository<Comments, Long> {
    /** 목록에 보이는 댓글 c: 답글이 아니고, 지웠으면 지우지 않은 답글이 남아 있는 것 (#259) */
    String VISIBLE = "c.parentId IS NULL AND (c.deletedAt IS NULL " +
            "OR EXISTS (SELECT 1 FROM Comments r WHERE r.parentId = c.commentId AND r.deletedAt IS NULL)) ";

    /** 글의 댓글을 오래된 순으로. 답글은 findReplies로 따로 한 번에 읽는다 (#259) */
    @Query(value = "SELECT c FROM Comments c LEFT JOIN FETCH c.member WHERE c.board.boardId = :boardId AND " + VISIBLE +
            "ORDER BY c.createdAt, c.commentId",
            countQuery = "SELECT COUNT(c) FROM Comments c WHERE c.board.boardId = :boardId AND " + VISIBLE)
    Page<Comments> findVisible(@Param("boardId") Long boardId, Pageable pageable);

    @Query("SELECT r FROM Comments r LEFT JOIN FETCH r.member WHERE r.parentId IN :parentIds AND r.deletedAt IS NULL " +
            "ORDER BY r.createdAt, r.commentId")
    List<Comments> findReplies(@Param("parentIds") List<Long> parentIds);

    /** 목록에서 이 댓글보다 앞에 있는 댓글 수. 몇 번째 쪽에 있는지 계산한다 (#259) */
    @Query("SELECT COUNT(c) FROM Comments c, Comments me WHERE me.commentId = :commentId AND c.board = me.board AND " + VISIBLE +
            "AND (c.createdAt < me.createdAt OR (c.createdAt = me.createdAt AND c.commentId < me.commentId))")
    long countBefore(@Param("commentId") Long commentId);

    /** 내가 쓴 댓글과 답글 (#263). 지운 글에 단 것은 열어 볼 글이 없어 뺀다. 답글을 단 댓글이 지워진 것은 글에 그대로 보이므로 넣는다 */
    @Query("SELECT new org.example.stockradar.feature.board.dto.MyCommentDto(" +
            "c.commentId, c.content, b.boardId, b.boardTitle, c.createdAt) " +
            "FROM Comments c JOIN c.board b WHERE c.member.memberId = :memberId AND c.deletedAt IS NULL AND b.deletedAt IS NULL " +
            "ORDER BY c.createdAt DESC, c.commentId DESC")
    Page<MyCommentDto> findMine(@Param("memberId") String memberId, Pageable pageable);

    /** 지운 댓글은 없는 것으로 본다 (#112) */
    Optional<Comments> findByCommentIdAndDeletedAtIsNull(Long commentId);

    /** 답글을 달 댓글을 잠그고 아직 있는지 본다 (#259). 글 행을 잠근 뒤에 부른다 (#107) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Comments c WHERE c.commentId = :commentId AND c.deletedAt IS NULL")
    Optional<Comments> findForReply(@Param("commentId") Long commentId);

    /** 이미 지운 댓글이면 0. 같은 댓글을 동시에 지워도 한 번만 1을 돌려준다 (#205). 글 행을 잠근 뒤에 부른다 (#107) */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Comments c SET c.deletedAt = :now, c.deletedByAdmin = :byAdmin WHERE c.commentId = :commentId AND c.deletedAt IS NULL")
    int softDelete(@Param("commentId") Long commentId, @Param("now") LocalDateTime now, @Param("byAdmin") boolean byAdmin);

    /** 관리자가 지운 댓글을 되살린다 (#353). 쓴 사람이 지웠거나 이미 되살렸으면 0. 글 행을 잠근 뒤에 부른다 (#107) */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Comments c SET c.deletedAt = NULL, c.deletedByAdmin = FALSE WHERE c.commentId = :commentId AND c.deletedByAdmin = TRUE")
    int restore(@Param("commentId") Long commentId);

    /** 내용을 고치고 수정 시각을 찍는다 (#344). 그사이 지운 댓글이면 0이고 아무것도 바꾸지 않는다. 댓글 행만 잠근다 */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Comments c SET c.content = :content, c.updatedAt = :now WHERE c.commentId = :commentId AND c.deletedAt IS NULL")
    int edit(@Param("commentId") Long commentId, @Param("content") String content, @Param("now") LocalDateTime now);

    /** 작성 3개월이 지난 비회원 댓글의 IP를 지운다 (#215, ADR 0023). 지운 댓글도 포함한다 */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Comments c SET c.guestIp = NULL WHERE c.guestIp IS NOT NULL AND c.createdAt < :before")
    int clearGuestIpBefore(@Param("before") LocalDateTime before);

    /** 탈퇴한 회원의 댓글을 작성자 없이 남긴다 (#167) */
    @Modifying
    @Query("UPDATE Comments c SET c.member = NULL WHERE c.member.memberCode = :memberCode")
    void clearMember(@Param("memberCode") Long memberCode);
}
