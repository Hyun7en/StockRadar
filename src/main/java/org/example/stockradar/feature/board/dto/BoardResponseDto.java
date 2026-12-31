package org.example.stockradar.feature.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.board.entity.BoardCategory;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * @author Hyun7en
 */

@NoArgsConstructor
@Data
public class BoardResponseDto {

    private Long boardId;
    private String boardTitle;
    private String content;
    private BoardCategory category;
    /** 글의 모델 slug. 지금 추적하지 않는 모델일 수 있다 (#255) */
    @Schema(nullable = true)
    private String model;
    private Long viewCount;
    private Long commentCount;
    private Long likeCount;
    private LocalDateTime createdAt;
    @Schema(nullable = true)
    private LocalDateTime updatedAt;
    // 작성자 정보. memberId는 이메일이라 응답에 내보내지 않고 mine 계산에만 쓴다
    @JsonIgnore
    private Long memberCode;
    @JsonIgnore
    private String memberId;
    private String nickname;
    /** 요청한 회원이 작성자인지 (수정·삭제 버튼 표시용) */
    private boolean mine;

    /** 요청한 회원이 추천한 글인지 (#257). 상세에서만 채우고 목록에서는 늘 false */
    private boolean liked;

    /** 비회원이 쓴 글인지 (#215). 고치거나 지울 때 글 비밀번호를 받는다 */
    private boolean guest;

    /** 글에 붙은 사진을 순서대로 (#275). 상세에서만 채우고 목록 응답에는 이 필드가 없다 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(nullable = true, description = "글에 붙은 사진을 순서대로. 글 목록과 인기글에는 없다")
    private List<BoardImageDto> images;

    /** 첫 사진의 번호 (#338). 글 목록에서만 채운다 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(nullable = true, description = "글에 붙은 첫 사진의 번호. 글 목록에만 있고, 사진이 없으면 필드가 없다")
    private UUID thumbnail;

    /** 회원 글 (테스트에서 쓴다) */
    public BoardResponseDto(Long boardId, String boardTitle, String content, Long viewCount, Long commentCount,
                            LocalDateTime createdAt, LocalDateTime updatedAt,
                            Long memberCode, String memberId, String nickname) {
        this(boardId, boardTitle, content, BoardCategory.FREE, null, viewCount, commentCount, 0L, createdAt, updatedAt, memberCode, memberId, nickname, null);
    }

    /**
     * BoardRepository의 JPQL 생성자 프로젝션용. 탈퇴한 회원의 글은 작성자 정보가 모두 null이고,
     * 비회원 글은 회원 정보 대신 guestNickname이 있다 (#215)
     */
    public BoardResponseDto(Long boardId, String boardTitle, String content, BoardCategory category, String model,
                            Long viewCount, Long commentCount, Long likeCount, LocalDateTime createdAt, LocalDateTime updatedAt,
                            Long memberCode, String memberId, String nickname, String guestNickname) {
        this.boardId = boardId;
        this.boardTitle = boardTitle;
        this.content = content;
        this.category = category;
        this.model = model;
        this.viewCount = viewCount;
        this.commentCount = commentCount;
        this.likeCount = likeCount;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.memberCode = memberCode;
        this.memberId = memberId;
        this.guest = guestNickname != null;
        this.nickname = nickname != null ? nickname : guestNickname != null ? guestNickname : Member.WITHDRAWN_NAME;
    }

    /** viewerId: 로그인한 회원의 memberId, 비로그인은 null */
    public BoardResponseDto markMine(String viewerId) {
        this.mine = viewerId != null && viewerId.equals(memberId);
        return this;
    }
}
