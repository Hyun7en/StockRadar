package org.example.stockradar.feature.auth.accesslog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 관리자가 관리자 API를 한 번 부른 기록 (#283, ADR 0030). 이메일과 본문, 응답 내용은 넣지 않는다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminAccessLog {

    static final int MAX_PATH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long adminAccessLogId;

    /** 탈퇴해도 남도록 회원과 잇지 않고 번호만 둔다 */
    @Column(nullable = false)
    private Long memberCode;

    @Column(nullable = false)
    private LocalDateTime accessedAt;

    @Column(nullable = false, length = 45)
    private String ip;

    @Column(nullable = false, length = 10)
    private String method;

    @Column(nullable = false, length = MAX_PATH)
    private String path;

    public AdminAccessLog(Long memberCode, LocalDateTime accessedAt, String ip, String method, String path) {
        this.memberCode = memberCode;
        this.accessedAt = accessedAt;
        this.ip = ip;
        this.method = method;
        this.path = path.length() > MAX_PATH ? path.substring(0, MAX_PATH) : path;
    }
}
