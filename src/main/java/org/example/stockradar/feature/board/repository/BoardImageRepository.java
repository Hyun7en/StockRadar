package org.example.stockradar.feature.board.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.board.dto.BoardImageDto;
import org.example.stockradar.feature.board.entity.BoardImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** 글에 붙이는 사진 (#275) */
public interface BoardImageRepository extends JpaRepository<BoardImage, UUID> {

    /** 글에 붙은 사진을 순서대로 */
    @Query("SELECT new org.example.stockradar.feature.board.dto.BoardImageDto(i.imageId, i.width, i.height) " +
            "FROM BoardImage i WHERE i.board.boardId = :boardId ORDER BY i.displayOrder")
    List<BoardImageDto> findByBoardId(@Param("boardId") Long boardId);

    /** 글마다 첫 사진 (#338). 목록 한 쪽을 한 번에 읽는다 */
    @Query("SELECT i FROM BoardImage i WHERE i.board.boardId IN :boardIds AND i.displayOrder = 0")
    List<BoardImage> findFirstOf(@Param("boardIds") Collection<Long> boardIds);

    /** 지우지 않은 글에 붙은 사진인지 */
    @Query("SELECT COUNT(i) > 0 FROM BoardImage i JOIN i.board b WHERE i.imageId = :imageId AND b.deletedAt IS NULL")
    boolean isVisible(@Param("imageId") UUID imageId);

    /** 사진을 붙이거나 떼기 전에 잠근다. 늘 번호 순서로 잠가 서로 기다리다 멈추지 않는다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM BoardImage i WHERE i.imageId IN :imageIds ORDER BY i.imageId")
    List<BoardImage> lockAll(@Param("imageIds") Collection<UUID> imageIds);

    /** 저장된 사진 전체의 크기 */
    @Query("SELECT COALESCE(SUM(i.sizeBytes), 0) FROM BoardImage i")
    long sumSizeBytes();

    @Query("SELECT i.imageId FROM BoardImage i WHERE i.board IS NULL AND i.unattachedAt < :before")
    List<UUID> findUnattachedBefore(@Param("before") LocalDateTime before);

    /** 그사이 글에 붙었으면 지우지 않고 0을 돌려준다 */
    @Modifying
    @Query("DELETE FROM BoardImage i WHERE i.imageId = :imageId AND i.board IS NULL AND i.unattachedAt < :before")
    int deleteUnattached(@Param("imageId") UUID imageId, @Param("before") LocalDateTime before);

    /** 탈퇴한 회원의 사진을 올린 사람 없이 남긴다 */
    @Modifying
    @Query("UPDATE BoardImage i SET i.member = NULL WHERE i.member.memberCode = :memberCode")
    void clearMember(@Param("memberCode") Long memberCode);
}
