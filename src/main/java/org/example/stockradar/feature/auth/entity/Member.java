package org.example.stockradar.feature.auth.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.example.stockradar.feature.inquiry.entity.CustomerInquiry;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.Comments;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "member")
public class Member {

    /** 탈퇴한 회원이 남긴 글의 작성자 이름 (#167). 공백이 있어 닉네임으로는 만들 수 없다 */
    public static final String WITHDRAWN_NAME = "탈퇴한 회원";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_code")
    private Long memberCode;  // PK, Auto Increment

    @Column(name = "member_id", unique = true, nullable = false, length = 50)
    private String memberId;  // 이메일/아이디 (Unique)

    @Column(name = "member_pw", nullable = false)
    private String memberPw;  // 비밀번호 (BCrypt 등 해싱된 값)

    @Column(name = "nickname", unique = true, nullable = false, length = 20)
    private String nickname;  // 게시판에 보이는 이름 (NicknamePolicy, #199)

    @Column(name = "member_phone")
    private String memberPhone; // 연락처(선택)

    @Column(name = "discord_user_id", unique = true, length = 32)
    private String discordUserId; // 연결한 Discord 계정 ID. 소셜 로그인 식별 + DM 알림용 (#35, #80)

    @Column(name = "google_id", unique = true)
    private String googleId; // 연결한 Google 계정 ID(sub) (#80)

    @Column(name = "naver_id", unique = true)
    private String naverId; // 연결한 네이버 계정 ID (#80)

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private Role role;  // MEMBER, ADMIN

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "last_modified_at", nullable = false)
    private LocalDateTime lastModifiedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.lastModifiedAt = LocalDateTime.now();
        if (this.role == null) {
            this.role = Role.MEMBER; // 회원가입 시 기본 MEMBER
        }
    }
    //고객문의 관계설정(진오)
    @OneToMany(mappedBy = "member", fetch = FetchType.LAZY, cascade = CascadeType.ALL)
    private List<CustomerInquiry> customerInquiries = new ArrayList<>();

    //게시판 관계설정(진오)
    @OneToMany(mappedBy = "member", fetch = FetchType.LAZY, cascade = CascadeType.ALL)
    private List<Board> boards = new ArrayList<>();

    //댓글과 관계설정(진오)
    @OneToMany(mappedBy = "member", fetch = FetchType.LAZY, cascade = CascadeType.ALL)
    private List<Comments> comments = new ArrayList<>();

    @PreUpdate
    protected void onUpdate() {
        this.lastModifiedAt = LocalDateTime.now();
    }

    /** 소셜 계정(제공자 고유 ID)을 연결한다. provider: naver, google, discord */
    public void linkSocial(String provider, String providerId) {
        switch (provider) {
            case "discord" -> this.discordUserId = providerId;
            case "google" -> this.googleId = providerId;
            case "naver" -> this.naverId = providerId;
            default -> throw new IllegalArgumentException("지원하지 않는 소셜 제공자: " + provider);
        }
    }

    public void unlinkSocial(String provider) {
        linkSocial(provider, null);
    }

    /** 연결한 소셜 제공자 목록 (내 정보 화면용) */
    public List<String> linkedProviders() {
        List<String> providers = new ArrayList<>();
        if (naverId != null) providers.add("naver");
        if (googleId != null) providers.add("google");
        if (discordUserId != null) providers.add("discord");
        return providers;
    }

    /** 비밀번호로 로그인할 수 있는 회원인지 (소셜 로그인으로만 만든 회원은 비밀번호가 비어 있다) */
    public boolean hasPassword() {
        return memberPw != null && !memberPw.isBlank();
    }

    // 편의상 추가한 생성자
    public Member(String memberId, String memberPw, String nickname, String memberPhone, Role role) {
        this.memberId = memberId;
        this.memberPw = memberPw;
        this.nickname = nickname;
        this.memberPhone = memberPhone;
        this.role = role;
    }
}