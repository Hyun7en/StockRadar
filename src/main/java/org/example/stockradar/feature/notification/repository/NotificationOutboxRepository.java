package org.example.stockradar.feature.notification.repository;

import org.example.stockradar.feature.notification.entity.NotificationOutbox;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, Long> {

    /**
     * afterId 다음의, 지금 보내도 되는 알림. 재고와 목표가 알림은 since 뒤에 확인한 재고와 가격이 여전히 맞을 때만 고른다 (ADR 0018).
     * 맞지 않는 줄은 남겨 둔다. 다시 맞으면 나가고, 새 변화가 생기면 NotificationOutboxService가 바꾼다
     */
    @Query("SELECT o FROM NotificationOutbox o JOIN FETCH o.interestProduct ip JOIN FETCH ip.member "
            + "JOIN FETCH ip.productStore ps JOIN FETCH ps.product WHERE o.notificationOutboxId > :afterId AND ("
            + "o.type = NotificationType.REGISTRATION OR ps.lastUpdated >= :since AND ("
            + "o.type = NotificationType.STOCK_CHANGE AND ps.availability = o.availability "
            + "OR o.type = NotificationType.TARGET_PRICE AND ps.availability = 1 AND ps.currentPrice <= ip.targetPrice "
            + "AND ip.targetNotifiedAt IS NOT NULL)) ORDER BY o.notificationOutboxId")
    Optional<NotificationOutbox> findNextSendable(@Param("afterId") Long afterId, @Param("since") LocalDateTime since, Limit limit);

    @Query("SELECT o.notificationOutboxId FROM NotificationOutbox o WHERE o.type = :type AND o.interestProduct.id IN :interestProductIds")
    List<Long> findIds(@Param("type") NotificationType type, @Param("interestProductIds") Collection<Long> interestProductIds);

    /** 이미 지워진 줄이 있어도 예외가 나지 않는다. 발행을 마친 쪽과 새 변화를 적는 쪽이 같은 줄을 지울 수 있다 */
    @Transactional
    @Modifying
    @Query("DELETE FROM NotificationOutbox o WHERE o.notificationOutboxId IN :ids")
    int deleteByIds(@Param("ids") Collection<Long> ids);
}
