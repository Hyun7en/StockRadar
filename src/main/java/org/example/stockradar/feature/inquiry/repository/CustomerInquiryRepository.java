package org.example.stockradar.feature.inquiry.repository;

import jakarta.persistence.LockModeType;
import org.example.stockradar.feature.inquiry.dto.MyInquiryDto;
import org.example.stockradar.feature.inquiry.dto.MyInquirySummaryDto;
import org.example.stockradar.feature.inquiry.entity.CustomerInquiry;
import org.example.stockradar.feature.inquiry.entity.InquiryStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CustomerInquiryRepository extends JpaRepository<CustomerInquiry, Long> {

    /** 목록에서 문의자를 바로 읽으므로 함께 가져온다 (N+1 방지, #141) */
    @EntityGraph(attributePaths = "member")
    List<CustomerInquiry> findByInquiryStatus(InquiryStatus inquiryStatus);

    /** 답변, 고치기, 취소, 읽음이 서로 엇갈리지 않게 문의를 잠근다. 모두 이 줄을 먼저 잡고, 한 사람씩 지난다 (#342) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM CustomerInquiry i WHERE i.inquiryId = :inquiryId")
    Optional<CustomerInquiry> findForUpdate(@Param("inquiryId") Long inquiryId);

    String MY_INQUIRY = "SELECT new org.example.stockradar.feature.inquiry.dto.MyInquiryDto(i.inquiryId, i.inquiryCategory, i.inquiryTitle, "
            + "i.inquiryContent, i.createdAt, p.processingContent, p.finishTime, p.updatedAt, p.unread) "
            + "FROM CustomerInquiry i LEFT JOIN CustomerInquiryProcessing p ON p.customerInquiry = i ";

    /** 내 문의와 답변. 최근에 문의한 것부터 (#342) */
    @Query(value = MY_INQUIRY + "WHERE i.member.memberId = :memberId AND (:category IS NULL OR i.inquiryCategory = :category) ORDER BY i.inquiryId DESC",
            countQuery = "SELECT COUNT(i) FROM CustomerInquiry i WHERE i.member.memberId = :memberId AND (:category IS NULL OR i.inquiryCategory = :category)")
    Page<MyInquiryDto> findMine(@Param("memberId") String memberId, @Param("category") Integer category, Pageable pageable);

    @Query(MY_INQUIRY + "WHERE i.inquiryId = :inquiryId")
    MyInquiryDto findDto(@Param("inquiryId") Long inquiryId);

    /** 내가 문의한 적이 있는 분류와, 분류마다 새 답변의 수 */
    @Query("SELECT new org.example.stockradar.feature.inquiry.dto.MyInquirySummaryDto$InquiryCategoryDto(i.inquiryCategory, SUM(CASE WHEN p.unread = TRUE THEN 1L ELSE 0L END)) "
            + "FROM CustomerInquiry i LEFT JOIN CustomerInquiryProcessing p ON p.customerInquiry = i "
            + "WHERE i.member.memberId = :memberId GROUP BY i.inquiryCategory ORDER BY i.inquiryCategory")
    List<MyInquirySummaryDto.InquiryCategoryDto> countNewAnswers(@Param("memberId") String memberId);

    long countByInquiryStatus(InquiryStatus inquiryStatus);

    /** 탈퇴하는 회원의 문의를 모두 잠근다. findForUpdate와 같은 줄이라, 그사이 답변이 달리거나 새 문의가 생기지 않는다 (#366) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM CustomerInquiry i WHERE i.member.memberCode = :memberCode ORDER BY i.inquiryId")
    List<CustomerInquiry> lockByMemberCode(@Param("memberCode") Long memberCode);

    /** 탈퇴 (#167) */
    @Modifying
    @Query("DELETE FROM CustomerInquiry e WHERE e.member.memberCode = :memberCode")
    void deleteByMemberCode(@Param("memberCode") Long memberCode);
}
