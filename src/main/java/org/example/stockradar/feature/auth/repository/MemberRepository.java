package org.example.stockradar.feature.auth.repository;

import org.example.stockradar.feature.auth.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface MemberRepository extends JpaRepository<Member, Long> {
    Member findByMemberId(String memberId);

    // 소셜 로그인: 제공자 고유 ID로 연결된 회원 (#80)
    Member findByDiscordUserId(String discordUserId);

    Member findByGoogleId(String googleId);

    Member findByNaverId(String naverId);

    // 여러 회원을 반환하기 위해 List<Member> 메서드를 사용
    List<Member> findAllByMemberPhone(String memberPhone);

    /**
     * 만든 지 오래된 체험 계정 (#196). 아이디에 @가 있으면 demo_로 시작하는 이메일로 가입한 회원이고,
     * 소셜 계정을 연결했으면 계속 쓰려는 회원이라 뺀다
     */
    @Query("SELECT m.memberId FROM Member m WHERE m.memberId LIKE 'demo!_%' ESCAPE '!' AND m.memberId NOT LIKE '%@%' "
            + "AND m.createdAt < :before AND m.googleId IS NULL AND m.naverId IS NULL AND m.discordUserId IS NULL")
    List<String> findExpiredDemoMemberIds(@Param("before") LocalDateTime before);

    /** 탈퇴 (#167). 엔티티로 지우면 Member의 cascade로 게시글·댓글까지 지워지므로 쿼리로 행만 지운다 */
    @Modifying
    @Query("DELETE FROM Member m WHERE m.memberCode = :memberCode")
    void deleteRowByMemberCode(@Param("memberCode") Long memberCode);
}
