package org.example.stockradar.feature.notification.repository;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.crawl.entity.ProductStore;
import org.example.stockradar.feature.notification.dto.InterestProductResponseDto;
import org.example.stockradar.feature.notification.entity.InterestProduct;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * @author Hyun7en
 */

public interface InterestProductRepository extends JpaRepository<InterestProduct, Long> {

    boolean existsByMemberAndProductStore(Member member, ProductStore productStore);

    Page<InterestProduct> findByMember_MemberId(String memberId, Pageable pageable);

    Optional<InterestProduct> findByMember_MemberIdAndProductStore_ProductStoreId(String memberId, Long productStoreId);

    // 트랜잭션 밖(스케줄러)에서 회원 정보를 읽으므로 member를 함께 조회한다
    @Query("SELECT ip FROM InterestProduct ip JOIN FETCH ip.member WHERE ip.productStore.productStoreId = :productStoreId")
    List<InterestProduct> findWithMemberByProductStoreId(@Param("productStoreId") Long productStoreId);
}
