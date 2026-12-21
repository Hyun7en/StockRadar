package org.example.stockradar.feature.board.repository;

import org.example.stockradar.feature.board.entity.Comments;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;



/**
 * @author Hyun7en
 */
public interface CommentRepository extends JpaRepository<Comments, Long> {
    Page<Comments> findByBoardBoardIdAndDeletedAtIsNull(Long boardId, Pageable pageable);

    /** 지운 댓글은 없는 것으로 본다 (#112) */
    Optional<Comments> findByCommentIdAndDeletedAtIsNull(Long commentId);

    /** 탈퇴한 회원의 댓글을 작성자 없이 남긴다 (#167) */
    @Modifying
    @Query("UPDATE Comments c SET c.member = NULL WHERE c.member.memberCode = :memberCode")
    void clearMember(@Param("memberCode") Long memberCode);
}
