package org.example.stockradar.feature.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 바꾸기 전 닉네임. heldUntil까지 예전 주인만 쓸 수 있다 (#362) */
@Getter
@NoArgsConstructor
@Entity
@Table(name = "nickname_hold")
public class NicknameHold {

    @Id
    @Column(name = "nickname", nullable = false, length = 20)
    private String nickname;

    @Column(name = "member_code", nullable = false)
    private Long memberCode;

    @Column(name = "held_until", nullable = false)
    private LocalDateTime heldUntil;
}
