package org.example.stockradar.feature.notification.entity;

import com.fasterxml.jackson.annotation.JsonProperty;

// 알림 종류. @JsonProperty는 Kafka 메시지에 쓰는 이름이다. 바꾸면 토픽에 남아 있는 메시지를 읽지 못한다 (#309)
public enum NotificationType {
    @JsonProperty("registration")
    REGISTRATION,
    @JsonProperty("stockChange")
    STOCK_CHANGE,
    @JsonProperty("targetPrice")
    TARGET_PRICE
}
