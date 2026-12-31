package org.example.stockradar.feature.inquiry.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "inquiry_processing")
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerInquiryProcessing {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(nullable = false, unique = true)
    private Long processingId;

    @Column(nullable = false)
    private String processingTitle;

    @Column(nullable = false)
    private String processingContent;

    @Column(columnDefinition = "DATETIME DEFAULT CURRENT_TIMESTAMP")
    private LocalDateTime finishTime;

    /** 답변 메일의 상태. null이면 상태를 남기기 전에 보낸 답변이라 갔는지 모른다 (#336) */
    @Enumerated(EnumType.STRING)
    private InquiryMailStatus mailStatus;

    /** 메일을 보내기 시작한 때. 다시 보내면 바뀐다 */
    private LocalDateTime mailRequestedAt;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "inquiryId")
    @ToString.Exclude // 순환 참조 방지
    private CustomerInquiry customerInquiry;

    @PrePersist
    protected void onCreate() {
        finishTime = LocalDateTime.now();
    }

}
