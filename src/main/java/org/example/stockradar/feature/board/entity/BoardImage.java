package org.example.stockradar.feature.board.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.example.stockradar.feature.auth.entity.Member;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

/** 글에 붙이는 사진 (#275, ADR 0029). 올릴 때는 어느 글에도 붙지 않고, 글을 저장할 때 붙는다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BoardImage {

    /** 서버가 만든다. 파일 이름과 주소에 쓴다 */
    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 36)
    private UUID imageId;

    /** 올린 회원. 탈퇴하면 비운다 */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "memberCode")
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "boardId")
    private Board board;

    /** 글 안에서의 순서 (0부터) */
    private Integer displayOrder;

    @Column(nullable = false)
    private int width;

    @Column(nullable = false)
    private int height;

    @Column(nullable = false)
    private long sizeBytes;

    /** 올린 때나 마지막으로 글에서 뗀 때 */
    @Column(nullable = false)
    private LocalDateTime unattachedAt;

    public BoardImage(UUID imageId, Member member, int width, int height, long sizeBytes) {
        this.imageId = imageId;
        this.member = member;
        this.width = width;
        this.height = height;
        this.sizeBytes = sizeBytes;
        this.unattachedAt = LocalDateTime.now();
    }

    /** 글쓴이가 올렸고, 아무 글에도 붙지 않았거나 이 글에 붙은 사진인지 */
    public boolean canAttachTo(Board target) {
        return member != null && target.getMember() != null
                && member.getMemberCode().equals(target.getMember().getMemberCode())
                && (board == null || isAttachedTo(target));
    }

    public boolean isAttachedTo(Board target) {
        return board != null && board.getBoardId().equals(target.getBoardId());
    }

    public void attach(Board target, int order) {
        this.board = target;
        this.displayOrder = order;
    }

    public void detach() {
        this.board = null;
        this.displayOrder = null;
        this.unattachedAt = LocalDateTime.now();
    }
}
