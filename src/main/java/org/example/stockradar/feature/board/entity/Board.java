package org.example.stockradar.feature.board.entity;

import jakarta.persistence.*;
import lombok.*;
import org.example.stockradar.feature.auth.entity.Member;
import org.hibernate.annotations.DynamicUpdate;


import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * @author Hyun7en
 */

@Entity
@DynamicUpdate
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Board {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long boardId;

    @Column(nullable = false, length = 100)
    private String boardTitle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private BoardCategory category = BoardCategory.FREE;

    /** 글의 모델. TrackedModel의 slug를 글자로 둬서, 추적 모델에서 빠져도 글을 읽을 수 있다 (#255) */
    @Column(length = 20)
    private String model;

    // 조회수
    @Column(nullable = false,columnDefinition = "bigint default 0")
    private Long viewCount;

    // 댓글 수
    @Column(nullable = false, columnDefinition = "bigint default 0")
    private Long commentCount;

    /** 추천 수 (#257). board_like의 줄 수와 같다 */
    @Column(nullable = false)
    @Builder.Default
    private Long likeCount = 0L;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column
    private LocalDateTime updatedAt;

    @Column
    private LocalDateTime deletedAt;

    // 비회원이 쓴 글 (#215, ADR 0023). 닉네임이 있으면 비회원 글이고 member는 비어 있다
    @Column(length = 20)
    private String guestNickname;

    /** BCrypt. 응답에 내보내지 않는다 */
    @Column(length = 100)
    private String guestPassword;

    /** 관리자만 본다. 작성 3개월 뒤 지운다 (GuestIpCleanupScheduler) */
    @Column(length = 45)
    private String guestIp;

    @PrePersist
    protected void onPrePersist() {
        if (this.viewCount == null) {
            this.viewCount = 0L;
        }
        if (this.commentCount == null) {
            this.commentCount = 0L;
        }
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }

    //멤버와 관계 설정
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name="memberCode")
    private Member member;

    // Board와 Board_Content는 1:1 관계로 가정 (Board_Content의 board_id가 유니크하다고 가정)
    @OneToOne(mappedBy = "board", fetch = FetchType.LAZY, cascade = CascadeType.ALL)
    private BoardContent boardContent;

    // Board와 Comments는 1:N 관계 (Comments 테이블의 board_id가 FK)
    @OneToMany(mappedBy = "board", fetch = FetchType.LAZY, cascade = CascadeType.ALL)
    @Builder.Default
    private List<Comments> comments = new ArrayList<>();

    // 엔터티 업데이트를 위한 도메인 메서드. 수정 시각은 작성자가 고칠 때만 찍는다 (#125)
    // (@PreUpdate는 삭제에도 찍히고, 내용(BoardContent)만 바꾸면 Board 행이 안 바뀌어 안 찍혔다)
    public void updateBoard(String boardTitle, BoardCategory category, String model) {
        this.boardTitle = boardTitle;
        this.category = category;
        this.model = model;
        this.updatedAt = LocalDateTime.now();
    }

    // BoardContent 연결을 위한 편의 메서드
    public void addBoardContent(BoardContent boardContent) {
        this.boardContent = boardContent;
        boardContent.linkBoard(this);
    }

    public boolean isGuest() {
        return this.guestNickname != null;
    }

    public void softDelete() {
        this.deletedAt = LocalDateTime.now();  //현재 시간으로 삭제 처리
    }

    public boolean isDeleted() {
        return this.deletedAt != null;
    }
}