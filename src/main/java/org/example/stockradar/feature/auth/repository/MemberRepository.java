package org.example.stockradar.feature.auth.repository;

import org.example.stockradar.feature.auth.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MemberRepository extends JpaRepository<Member, Long> {
    Member findByMemberId(String memberId);

    // 소셜 로그인: 제공자 고유 ID로 연결된 회원 (#80)
    Member findByDiscordUserId(String discordUserId);

    Member findByGoogleId(String googleId);

    Member findByNaverId(String naverId);

    // 여러 회원을 반환하기 위해 List<Member> 메서드를 사용
    List<Member> findAllByMemberPhone(String memberPhone);

}
