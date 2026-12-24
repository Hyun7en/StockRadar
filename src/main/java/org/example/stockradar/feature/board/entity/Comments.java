package org.example.stockradar.feature.board.entity;

import jakarta.persistence.*;
import lombok.*;
import org.example.stockradar.feature.auth.entity.Member;
import java.time.LocalDateTime;

/**
 * @author Hyun7en
 */

@Entity
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Comments {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long commentId;

    @Column( nullable = false, length = 225)
    private String content;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column
    private LocalDateTime updatedAt;

    @Column
    private LocalDateTime deletedAt;

    // 비회원이 쓴 댓글 (#215, ADR 0023). 닉네임이 있으면 비회원 댓글이고 member는 비어 있다
    @Column(length = 20)
    private String guestNickname;

    /** BCrypt. 응답에 내보내지 않는다 */
    @Column(length = 100)
    private String guestPassword;

    /** 관리자만 본다. 작성 3개월 뒤 지운다 (GuestIpCleanupScheduler) */
    @Column(length = 45)
    private String guestIp;

    //맴버와 관계설정 해
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "memberId")
    private Member member;

    // Comments는 Board와 다대일 관계
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "boardId")
    private Board board;

    /** 답글이면 어느 댓글의 답글인지 (#259). 한 단계만 있다 */
    @Column
    private Long parentId;

    @PrePersist
    protected void onPrePersist() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }

    @PreUpdate
    protected void onPreUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public boolean isGuest() {
        return this.guestNickname != null;
    }

}

