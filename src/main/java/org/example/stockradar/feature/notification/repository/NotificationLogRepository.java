package org.example.stockradar.feature.notification.repository;

import org.example.stockradar.feature.notification.entity.NotificationLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, Long> {
}
