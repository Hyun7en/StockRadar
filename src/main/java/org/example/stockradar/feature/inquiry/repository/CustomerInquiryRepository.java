package org.example.stockradar.feature.inquiry.repository;

import org.example.stockradar.feature.inquiry.entity.CustomerInquiry;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CustomerInquiryRepository extends JpaRepository<CustomerInquiry, Long> {

    /** 목록에서 문의자를 바로 읽으므로 함께 가져온다 (N+1 방지, #141) */
    @EntityGraph(attributePaths = "member")
    List<CustomerInquiry> findByInquiryStatus(int inquiryStatus);

    long countByInquiryStatus(int inquiryStatus);

    /** 탈퇴 (#167) */
    @Modifying
    @Query("DELETE FROM CustomerInquiry e WHERE e.member.memberCode = :memberCode")
    void deleteByMemberCode(@Param("memberCode") Long memberCode);
}
