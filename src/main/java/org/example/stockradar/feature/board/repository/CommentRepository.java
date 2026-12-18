package org.example.stockradar.feature.board.repository;

import org.example.stockradar.feature.board.entity.Comments;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;



/**
 * @author Hyun7en
 */
public interface CommentRepository extends JpaRepository<Comments, Long> {
    Page<Comments> findByBoardBoardIdAndDeletedAtIsNull(Long boardId, Pageable pageable);

    /** 지운 댓글은 없는 것으로 본다 (#112) */
    Optional<Comments> findByCommentIdAndDeletedAtIsNull(Long commentId);
}
