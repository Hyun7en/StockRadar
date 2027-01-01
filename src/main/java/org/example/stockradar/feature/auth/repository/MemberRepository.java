package org.example.stockradar.feature.auth.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.auth.dto.MemberCountsDto;
import org.example.stockradar.feature.auth.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {
    Member findByMemberId(String memberId);

    /** 내 제품, 내가 쓴 글, 내가 쓴 댓글 목록과 같은 조건으로 센다. freshSince보다 전에 확인한 재고는 목록에서 "확인 안 됨"이라 빼고 센다 (#322) */
    @Query("SELECT new org.example.stockradar.feature.auth.dto.MemberCountsDto(" +
            "(SELECT COUNT(i) FROM InterestProduct i WHERE i.member = m), " +
            "(SELECT COUNT(i) FROM InterestProduct i WHERE i.member = m AND i.productStore.availability = 1 AND i.productStore.lastUpdated >= :freshSince), " +
            "(SELECT COUNT(b) FROM Board b WHERE b.member = m AND b.deletedAt IS NULL), " +
            "(SELECT COUNT(c) FROM Comments c WHERE c.member = m AND c.deletedAt IS NULL AND c.board.deletedAt IS NULL)) " +
            "FROM Member m WHERE m.memberId = :memberId")
    Optional<MemberCountsDto> countMine(@Param("memberId") String memberId, @Param("freshSince") LocalDateTime freshSince);

    /** 같은 회원의 요청을 하나씩 처리할 때 회원 행을 잠근다 (알림 설정 저장, #218) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Member m WHERE m.memberId = :memberId")
    Optional<Member> findForUpdateByMemberId(@Param("memberId") String memberId);

    /** 대소문자만 다른 닉네임도 같은 것으로 본다 (컬럼 정렬 규칙, #199) */
    boolean existsByNickname(String nickname);

    // 소셜 로그인: 제공자 고유 ID로 연결된 회원 (#80)
    Member findByDiscordUserId(String discordUserId);

    Member findByGoogleId(String googleId);

    // 여러 회원을 반환하기 위해 List<Member> 메서드를 사용
    List<Member> findAllByMemberPhone(String memberPhone);

    /** 탈퇴 (#167). 엔티티로 지우면 Member의 cascade로 게시글·댓글까지 지워지므로 쿼리로 행만 지운다 */
    @Modifying
    @Query("DELETE FROM Member m WHERE m.memberCode = :memberCode")
    void deleteRowByMemberCode(@Param("memberCode") Long memberCode);
}
