package org.example.stockradar.feature.notification.repository;

import org.example.stockradar.feature.notification.entity.NotificationSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

/**
 * @author Hyun7en
 */

public interface NotificationSettingRepository extends JpaRepository<NotificationSetting, Long> {

    // 회원별 모든 알림 설정 조회
    List<NotificationSetting> findByMember_MemberId(String memberId);

    /** 탈퇴 (#167) */
    @Modifying
    @Query("DELETE FROM NotificationSetting e WHERE e.member.memberCode = :memberCode")
    void deleteByMemberCode(@Param("memberCode") Long memberCode);
}
