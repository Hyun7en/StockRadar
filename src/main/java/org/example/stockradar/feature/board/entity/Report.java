package org.example.stockradar.feature.board.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 글이나 댓글의 신고 (#265, ADR 0027). 대상은 boardId와 commentId 중 하나만 있다. 넣는 것은 ReportRepository.insert */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Report {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long reportId;

    private Long boardId;

    private Long commentId;

    /** 신고한 회원. 비회원이거나 탈퇴했으면 null */
    private Long memberCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportReason reason;

    @Column(length = 500)
    private String detail;

    /** 결과를 받을 이메일. 응답과 로그에 내보내지 않고, 처리하면 지운다 */
    @Column(length = 100)
    private String email;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime resolvedAt;

    @Enumerated(EnumType.STRING)
    private ReportResult result;

    /** 처리를 끝내고 이메일을 지운다. 보낼 주소는 부르는 쪽이 먼저 읽어 둔다 */
    public void resolve(ReportResult result, LocalDateTime now) {
        this.result = result;
        this.resolvedAt = now;
        this.email = null;
    }
}
