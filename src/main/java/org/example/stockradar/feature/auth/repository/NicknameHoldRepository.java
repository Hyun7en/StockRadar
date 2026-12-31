package org.example.stockradar.feature.auth.repository;

import org.example.stockradar.feature.auth.entity.NicknameHold;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface NicknameHoldRepository extends Repository<NicknameHold, String> {

    /** 같은 닉네임의 옛 줄(기한이 지났거나 내 것)이 있으면 덮어쓴다 */
    @Modifying
    @Query(value = "INSERT INTO nickname_hold (nickname, member_code, held_until) VALUES (:nickname, :memberCode, :until) " +
            "ON DUPLICATE KEY UPDATE nickname = :nickname, member_code = :memberCode, held_until = :until", nativeQuery = true)
    void hold(@Param("nickname") String nickname, @Param("memberCode") Long memberCode, @Param("until") LocalDateTime until);

    /** 다른 사람이 막아 둔 닉네임인지. 대소문자만 달라도 같은 것으로 본다 (컬럼 정렬 규칙). memberCode: 쓰려는 회원, 가입하는 사람이면 null */
    @Query("SELECT COUNT(h) > 0 FROM NicknameHold h WHERE h.nickname = :nickname AND h.heldUntil > :now " +
            "AND (:memberCode IS NULL OR h.memberCode <> :memberCode)")
    boolean isHeldByOther(@Param("nickname") String nickname, @Param("memberCode") Long memberCode, @Param("now") LocalDateTime now);

    @Modifying
    @Query("DELETE FROM NicknameHold h WHERE h.heldUntil <= :now")
    int deleteExpired(@Param("now") LocalDateTime now);
}
