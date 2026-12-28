package org.example.stockradar.feature.notification.repository;

import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, Long> {

    Optional<NotificationLog> findByEventIdAndChannel(String eventId, NotificationChannel channel);

    /** 탈퇴 (#167) */
    @Modifying
    @Query("DELETE FROM NotificationLog e WHERE e.member.memberCode = :memberCode")
    void deleteByMemberCode(@Param("memberCode") Long memberCode);
}
