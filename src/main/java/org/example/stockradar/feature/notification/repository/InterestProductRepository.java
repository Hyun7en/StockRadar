package org.example.stockradar.feature.notification.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.notification.dto.TrackedProductDto;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * @author Hyun7en
 */

public interface InterestProductRepository extends JpaRepository<InterestProduct, Long> {

    boolean existsByMemberAndProductStore(Member member, ProductStore productStore);

    /** 목록에 쓰는 제품, 분류, 판매처를 함께 읽는다. 줄마다 따로 조회하지 않는다 (#263) */
    @EntityGraph(attributePaths = {"productStore.product.category", "productStore.store"})
    Page<InterestProduct> findByMember_MemberId(String memberId, Pageable pageable);

    @Query("SELECT new org.example.stockradar.feature.notification.dto.TrackedProductDto(ip.productStore.productStoreId, ip.targetPrice) "
            + "FROM InterestProduct ip WHERE ip.member.memberId = :memberId ORDER BY ip.productStore.productStoreId")
    List<TrackedProductDto> findTrackedProducts(@Param("memberId") String memberId);

    Optional<InterestProduct> findByMember_MemberIdAndProductStore_ProductStoreId(String memberId, Long productStoreId);

    /** 목표가를 정한 관심 제품. 알리는 동안 회원이 목표가를 바꿔 서로 덮어쓰지 않도록 잠근다 (#162) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ip FROM InterestProduct ip WHERE ip.productStore.productStoreId = :productStoreId AND ip.targetPrice IS NOT NULL")
    List<InterestProduct> findWithTargetPriceForUpdate(@Param("productStoreId") Long productStoreId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ip FROM InterestProduct ip WHERE ip.member.memberId = :memberId AND ip.productStore.productStoreId = :productStoreId")
    Optional<InterestProduct> findForUpdate(@Param("memberId") String memberId, @Param("productStoreId") Long productStoreId);

    // 트랜잭션 밖(스케줄러)에서 회원 정보를 읽으므로 member를 함께 조회한다
    @Query("SELECT ip FROM InterestProduct ip JOIN FETCH ip.member WHERE ip.productStore.productStoreId = :productStoreId")
    List<InterestProduct> findWithMemberByProductStoreId(@Param("productStoreId") Long productStoreId);

    /** 재고 알림을 받을 관심 제품. 알림을 저장하는 동안 지워지거나, 지우는 쪽과 잠그는 순서가 엇갈려 데드락이 나지 않게 잠근다 (#313) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ip FROM InterestProduct ip WHERE ip.productStore.productStoreId = :productStoreId")
    List<InterestProduct> findForUpdateByProductStoreId(@Param("productStoreId") Long productStoreId);

    /** 탈퇴 (#167) */
    @Modifying
    @Query("DELETE FROM InterestProduct e WHERE e.member.memberCode = :memberCode")
    void deleteByMemberCode(@Param("memberCode") Long memberCode);

    /**
     * 주소가 이 모양(LIKE)인 제품의 등록 중, 등록한 뒤에 재입고 알림을 보낸 것을 지운다. 체험 서버 정리용 (#201).
     * lastNotifiedAt은 발행보다 먼저 기록되므로, 아직 발행하지 않은 알림이 있으면 남겨 둔다. 지우면 알림도 함께 사라진다 (#313)
     */
    @Modifying
    @Query("DELETE FROM InterestProduct ip WHERE EXISTS (SELECT 1 FROM ProductStore ps WHERE ps = ip.productStore "
            + "AND ps.productUrl LIKE :productUrl AND ps.lastNotifiedAvailability = 1 AND ps.lastNotifiedAt > ip.createdAt) "
            + "AND NOT EXISTS (SELECT 1 FROM NotificationOutbox o WHERE o.interestProduct = ip)")
    int deleteAfterRestockNotified(@Param("productUrl") String productUrl);
}
