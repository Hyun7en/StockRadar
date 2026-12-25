package org.example.stockradar.feature.auth.accesslog;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

/** 남기는 것과 오래된 것을 지우는 것만 할 수 있게 JpaRepository를 쓰지 않는다 (ADR 0030) */
public interface AdminAccessLogRepository extends Repository<AdminAccessLog, Long> {

    AdminAccessLog save(AdminAccessLog log);

    @Modifying
    @Query("DELETE FROM AdminAccessLog l WHERE l.accessedAt < :before")
    int deleteAccessedBefore(@Param("before") LocalDateTime before);
}
