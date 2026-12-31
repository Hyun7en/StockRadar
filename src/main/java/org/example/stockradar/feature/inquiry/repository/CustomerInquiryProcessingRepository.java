package org.example.stockradar.feature.inquiry.repository;

import org.example.stockradar.feature.inquiry.entity.CustomerInquiryProcessing;
import org.example.stockradar.feature.inquiry.entity.InquiryMailStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface CustomerInquiryProcessingRepository extends JpaRepository<CustomerInquiryProcessing, Long> {

    /**
     * 답변 메일을 못 보냈다 (#336). 보내다 앱이 꺼지면 SENDING으로 남으므로, 보내기 시작한 지 오래된 것도 못 보낸 것으로 본다.
     * 화면에 보이는 상태(CustomerInquiryProcessingService.mailStatus)와 기준이 같아야 한다
     */
    String MAIL_FAILED = "(p.mailStatus = FAILED OR (p.mailStatus = SENDING AND p.mailRequestedAt < :sendingSince))";

    @EntityGraph(attributePaths = "customerInquiry.member")
    Optional<CustomerInquiryProcessing> findByCustomerInquiryInquiryId(Long inquiryId);

    /** 처리한 문의. 최근에 답변한 것부터, 문의와 문의자를 함께 가져온다 */
    @EntityGraph(attributePaths = "customerInquiry.member")
    Page<CustomerInquiryProcessing> findAllByOrderByFinishTimeDescProcessingIdDesc(Pageable pageable);

    @Query("SELECT COUNT(p) FROM CustomerInquiryProcessing p WHERE " + MAIL_FAILED)
    long countMailFailed(@Param("sendingSince") LocalDateTime sendingSince);

    /** 못 보낸 메일만 다시 보내는 중으로 바꾼다. 0이면 보낼 것이 없거나 다른 요청이 먼저 바꿨다 */
    @Modifying
    @Query("UPDATE CustomerInquiryProcessing p SET p.mailStatus = SENDING, p.mailRequestedAt = :requestedAt " +
            "WHERE p.customerInquiry.inquiryId = :inquiryId AND " + MAIL_FAILED)
    int restartMail(@Param("inquiryId") Long inquiryId, @Param("requestedAt") LocalDateTime requestedAt,
                    @Param("sendingSince") LocalDateTime sendingSince);

    /** 메일 결과를 적는다. 그사이 다시 보냈거나 문의자가 탈퇴했으면 아무것도 바꾸지 않는다 */
    @Transactional
    @Modifying
    @Query("UPDATE CustomerInquiryProcessing p SET p.mailStatus = :result " +
            "WHERE p.customerInquiry.inquiryId = :inquiryId AND p.mailRequestedAt = :requestedAt")
    void finishMail(@Param("inquiryId") Long inquiryId, @Param("requestedAt") LocalDateTime requestedAt,
                    @Param("result") InquiryMailStatus result);

    /**
     * 답변을 고치고 다시 새 답변으로 표시한다 (#342). 엔티티를 고쳐 저장하면 모든 열을 써서, 그사이 적힌 메일 결과를 덮는다.
     * 0이면 아직 답변이 없다
     */
    @Modifying
    @Query("UPDATE CustomerInquiryProcessing p SET p.processingContent = :content, p.updatedAt = :now, p.unread = TRUE "
            + "WHERE p.customerInquiry.inquiryId = :inquiryId")
    int editAnswer(@Param("inquiryId") Long inquiryId, @Param("content") String content, @Param("now") LocalDateTime now);

    /** 문의한 사람이 답변을 열어 봤다 (#342) */
    @Modifying
    @Query("UPDATE CustomerInquiryProcessing p SET p.unread = FALSE WHERE p.customerInquiry.inquiryId = :inquiryId")
    void markRead(@Param("inquiryId") Long inquiryId);

    /** 이 회원의 문의에 단 답변을 지운다. 문의보다 먼저 지워야 한다 (#167) */
    @Modifying
    @Query("DELETE FROM CustomerInquiryProcessing p WHERE p.customerInquiry.inquiryId IN " +
            "(SELECT i.inquiryId FROM CustomerInquiry i WHERE i.member.memberCode = :memberCode)")
    void deleteByMemberCode(@Param("memberCode") Long memberCode);
}
