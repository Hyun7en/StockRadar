package org.example.stockradar.feature.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;

/** 탈퇴한 이메일이나 소셜 계정을 알아보는 값. 원래 값은 남기지 않는다 (#367, ADR 0017) */
@Getter
@NoArgsConstructor
@Entity
@Table(name = "withdrawn_account")
public class WithdrawnAccount {

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "key_hash", nullable = false, length = 64)
    private String keyHash;

    /** 이날부터 다시 가입할 수 있다 */
    @Column(name = "blocked_until", nullable = false)
    private LocalDate blockedUntil;
}
