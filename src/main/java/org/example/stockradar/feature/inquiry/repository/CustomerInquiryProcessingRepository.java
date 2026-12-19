package org.example.stockradar.feature.inquiry.repository;

import org.example.stockradar.feature.inquiry.entity.CustomerInquiryProcessing;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface CustomerInquiryProcessingRepository extends JpaRepository<CustomerInquiryProcessing, Long> {

    /** 이 회원의 문의에 단 답변을 지운다. 문의보다 먼저 지워야 한다 (#167) */
    @Modifying
    @Query("DELETE FROM CustomerInquiryProcessing p WHERE p.customerInquiry.inquiryId IN " +
            "(SELECT i.inquiryId FROM CustomerInquiry i WHERE i.member.memberCode = :memberCode)")
    void deleteByMemberCode(@Param("memberCode") Long memberCode);
}
