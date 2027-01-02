package org.example.stockradar.feature.board.entity;

import jakarta.persistence.*;
import lombok.*;
import org.example.stockradar.feature.auth.entity.Member;
import java.time.LocalDateTime;

/**
 * @author Hyun7en
 */

@Entity
@Table(name = "comments")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Comment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long commentId;

    @Column( nullable = false, length = 225)
    private String content;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    /** 쓴 사람이 고친 때 (#344). CommentRepository.edit만 찍는다. 지우거나 IP를 비울 때는 바뀌지 않는다 */
    @Column
    private LocalDateTime updatedAt;

    @Column
    private LocalDateTime deletedAt;

    /** 관리자가 지웠다 (#353). 이것만 되살릴 수 있다. CommentRepository.softDelete와 restore만 바꾼다 */
    @Column(nullable = false)
    private boolean deletedByAdmin;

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

    // Comment는 Board와 다대일 관계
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

    public boolean isGuest() {
        return this.guestNickname != null;
    }

}

