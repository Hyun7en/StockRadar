package org.example.stockradar.feature.notification.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Builder;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.feature.notification.entity.NotificationType;

import java.util.List;

/**
 * @author Hyun7en
 */

@Builder(toBuilder = true)
public record NotificationEvent(
        Long interestProductId, // 관심 제품 ID
        Long productStoreId, // 판매처 제품 ID (발송 이력 notification_log 기준)
        List<NotificationChannel> channels, // 선택된 채널 목록
        String memberId, // 수신 회원 식별자 (연락처는 consumer에서 DB 조회)
        @JsonIgnore
        Long memberCode, // 수신 회원 PK (consumer에서 채움, 발송 이력용)

        // 연락처(개인정보)는 Kafka 메시지에 싣지 않고(@JsonIgnore), 로그에도 남기지 않음(toString)
        @JsonIgnore
        String phoneNumber, // SMS 전송용 전화번호
        @JsonIgnore
        String emailAddress, // 이메일 전송용 주소
        @JsonIgnore
        String discordUserId, // 디스코드 DM 전송용 사용자 ID
        String messageContent, // 기본 메시지 내용
        // 추가 정보
        String productName, // 제품 이름
        String productUrl, // 제품 URL
        String stockStatus, // 재고 변경이면 재고 상태, 목표가 도달과 목표가 이하 재입고이면 "850,000원 (목표가 860,000원)"
        NotificationType notificationType, // 알림 유형
        String eventId) { // 이벤트 번호(UUID). 같은 알림을 두 번 보내지 않는 기준. 전에 보낸 메시지에는 없다 (ADR 0031)

    /** 수신 회원의 아이디와 연락처가 로그에 남지 않게 */
    @Override
    public String toString() {
        return "NotificationEvent[interestProductId=" + interestProductId + ", productStoreId=" + productStoreId + ", channels=" + channels
                + ", memberCode=" + memberCode + ", messageContent=" + messageContent + ", productName=" + productName
                + ", productUrl=" + productUrl + ", stockStatus=" + stockStatus + ", notificationType=" + notificationType
                + ", eventId=" + eventId + "]";
    }
}
