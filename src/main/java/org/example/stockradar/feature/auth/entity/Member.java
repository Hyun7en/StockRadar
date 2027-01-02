package org.example.stockradar.feature.auth.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "member")
public class Member {

    /** 탈퇴한 회원이 남긴 글의 작성자 이름 (#167). 공백이 있어 닉네임으로는 만들 수 없다 */
    public static final String WITHDRAWN_NAME = "탈퇴한 회원";

    /** 닉네임을 바꾸고 다시 바꿀 수 있을 때까지. 예전 닉네임도 이만큼 막아 둔다 (#362) */
    public static final int NICKNAME_CHANGE_DAYS = 30;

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

    @Column(name = "nickname_changed_at")
    private LocalDateTime nicknameChangedAt; // 마지막으로 닉네임을 바꾼 때. 가입한 뒤 바꾼 적이 없으면 null (#362)

    @Column(name = "member_phone")
    private String memberPhone; // 연락처(선택)

    @Column(name = "confirm_writes", nullable = false)
    private boolean confirmWrites; // 내 글과 댓글을 고칠 때도 비밀번호를 확인할지. 비밀번호가 있어야 켤 수 있다 (#364)

    @Column(name = "discord_user_id", unique = true, length = 32)
    private String discordUserId; // 연결한 Discord 계정 ID. 소셜 로그인 식별 + DM 알림용 (#35, #80)

    @Column(name = "google_id", unique = true)
    private String googleId; // 연결한 Google 계정 ID(sub) (#80)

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

    @PreUpdate
    protected void onUpdate() {
        this.lastModifiedAt = LocalDateTime.now();
    }

    /** 닉네임을 다시 바꿀 수 있는 때. 지금 바꿀 수 있으면 null. 화면에는 날짜만 보이므로 그날이 시작될 때부터 된다 (#362) */
    public LocalDateTime nicknameChangeableAt(LocalDateTime now) {
        if (nicknameChangedAt == null) {
            return null;
        }
        LocalDateTime at = nicknameChangedAt.toLocalDate().plusDays(NICKNAME_CHANGE_DAYS).atStartOfDay();
        return now.isBefore(at) ? at : null;
    }

    public void changeNickname(String nickname, LocalDateTime now) {
        this.nickname = nickname;
        this.nicknameChangedAt = now;
    }

    /** 해싱한 비밀번호를 받는다 */
    public void changePassword(String encodedPassword) {
        this.memberPw = encodedPassword;
    }

    /** null이면 번호를 지운다 */
    public void changePhone(String phone) {
        this.memberPhone = phone;
    }

    public void changeConfirmWrites(boolean confirmWrites) {
        this.confirmWrites = confirmWrites;
    }

    /** 소셜 계정(제공자 고유 ID)을 연결한다. provider: google, discord */
    public void linkSocial(String provider, String providerId) {
        switch (provider) {
            case "discord" -> this.discordUserId = providerId;
            case "google" -> this.googleId = providerId;
            default -> throw new BusinessException(ErrorCode.INVALID_INPUT, "지원하지 않는 소셜 계정입니다.");
        }
    }

    public void unlinkSocial(String provider) {
        linkSocial(provider, null);
    }

    /** 연결한 소셜 제공자 목록 (내 정보 화면용) */
    public List<String> linkedProviders() {
        List<String> providers = new ArrayList<>();
        if (googleId != null) providers.add("google");
        if (discordUserId != null) providers.add("discord");
        return providers;
    }

    /** 이 소셜 계정이 이 회원에 연결된 것인지 (#366) */
    public boolean isLinkedTo(String provider, String providerId) {
        String linked = switch (provider) {
            case "discord" -> discordUserId;
            case "google" -> googleId;
            default -> null;
        };
        return linked != null && linked.equals(providerId);
    }

    /** 아이디가 이메일인지. 이메일을 받지 못한 소셜 계정은 제공자 번호로 만든 아이디다 (ADR 0011) */
    public boolean hasEmail() {
        return memberId.contains("@");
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