package org.example.stockradar.feature.notification.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.product.entity.ProductStore;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * @author Hyun7en
 */

public interface InterestProductRepository extends JpaRepository<InterestProduct, Long> {

    boolean existsByMemberAndProductStore(Member member, ProductStore productStore);

    Page<InterestProduct> findByMember_MemberId(String memberId, Pageable pageable);

    Optional<InterestProduct> findByMember_MemberIdAndProductStore_ProductStoreId(String memberId, Long productStoreId);

    /** 목표가를 정한 관심상품. 알리는 동안 회원이 목표가를 바꿔 서로 덮어쓰지 않도록 잠근다 (#162) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ip FROM InterestProduct ip WHERE ip.productStore.productStoreId = :productStoreId AND ip.targetPrice IS NOT NULL")
    List<InterestProduct> findWithTargetPriceForUpdate(@Param("productStoreId") Long productStoreId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ip FROM InterestProduct ip WHERE ip.member.memberId = :memberId AND ip.productStore.productStoreId = :productStoreId")
    Optional<InterestProduct> findForUpdate(@Param("memberId") String memberId, @Param("productStoreId") Long productStoreId);

    // 트랜잭션 밖(스케줄러)에서 회원 정보를 읽으므로 member를 함께 조회한다
    @Query("SELECT ip FROM InterestProduct ip JOIN FETCH ip.member WHERE ip.productStore.productStoreId = :productStoreId")
    List<InterestProduct> findWithMemberByProductStoreId(@Param("productStoreId") Long productStoreId);

    /** 탈퇴 (#167) */
    @Modifying
    @Query("DELETE FROM InterestProduct e WHERE e.member.memberCode = :memberCode")
    void deleteByMemberCode(@Param("memberCode") Long memberCode);

    /** 주소가 이 모양(LIKE)인 상품의 등록 중 before 이전 것을 지운다. 체험 서버 정리용 (#195) */
    @Modifying
    @Query("DELETE FROM InterestProduct ip WHERE ip.createdAt < :before AND ip.productStore.productStoreId IN "
            + "(SELECT ps.productStoreId FROM ProductStore ps WHERE ps.productUrl LIKE :productUrl)")
    int deleteByProductUrlCreatedBefore(@Param("productUrl") String productUrl, @Param("before") LocalDateTime before);
}
