package org.example.stockradar.feature.board.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.board.entity.Comments;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;



/**
 * @author Hyun7en
 */
public interface CommentRepository extends JpaRepository<Comments, Long> {
    Page<Comments> findByBoardBoardIdAndDeletedAtIsNull(Long boardId, Pageable pageable);

    /** 지울 댓글. 지운 댓글은 없는 것으로 보고, 같은 댓글을 동시에 지워 댓글 수가 두 번 줄지 않도록 잠근다 (#112, #205) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Comments> findByCommentIdAndDeletedAtIsNull(Long commentId);

    /**
     * 작성 3개월이 지난 비회원 댓글의 IP를 지운다 (#215, ADR 0023). 지운 댓글도 포함한다.
     * 쿼리로 바꿔 @PreUpdate(수정 시각)를 거치지 않는다
     */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Comments c SET c.guestIp = NULL WHERE c.guestIp IS NOT NULL AND c.createdAt < :before")
    int clearGuestIpBefore(@Param("before") LocalDateTime before);

    /** 탈퇴한 회원의 댓글을 작성자 없이 남긴다 (#167) */
    @Modifying
    @Query("UPDATE Comments c SET c.member = NULL WHERE c.member.memberCode = :memberCode")
    void clearMember(@Param("memberCode") Long memberCode);
}
