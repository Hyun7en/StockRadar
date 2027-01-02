package org.example.stockradar.feature.inquiry.entity;

import jakarta.persistence.*;
import lombok.*;
import org.example.stockradar.feature.auth.entity.Member;

import java.time.LocalDateTime;

@Getter
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerInquiry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(nullable = false, unique = true)
    private Long inquiryId;

    @Column(nullable = false)
    private Integer inquiryCategory;

    @Column(nullable = false)
    private String inquiryTitle;

    @Column(nullable = false)
    private String inquiryContent;

    @Enumerated(EnumType.ORDINAL)
    @Column(nullable = false)
    private InquiryStatus inquiryStatus;

    @Column(columnDefinition = "DATETIME DEFAULT CURRENT_TIMESTAMP")
    private LocalDateTime createdAt;

    /** 문의를 고친 때. 고친 적이 없으면 null (#342) */
    private LocalDateTime updatedAt;

    private String inquiryUrl;



    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "memberId")
    private Member member;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public void edit(String title, String content, LocalDateTime now) {
        this.inquiryTitle = title;
        this.inquiryContent = content;
        this.updatedAt = now;
    }

    public void markAnswered() {
        this.inquiryStatus = InquiryStatus.ANSWERED;
    }


}