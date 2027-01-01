package org.example.stockradar.feature.auth.service;

import lombok.extern.slf4j.Slf4j;
import net.nurigo.sdk.message.model.Message;
import net.nurigo.sdk.message.request.SingleMessageSendingRequest;
import net.nurigo.sdk.message.response.SingleMessageSentResponse;
import net.nurigo.sdk.message.service.DefaultMessageService;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class CoolsmsService {

    private final DefaultMessageService messageService;
    private final String sender;

    // API Key / Secret / 발신번호는 환경변수(COOLSMS_*)로 주입
    public CoolsmsService(@Value("${coolsms.api-key}") String apiKey,
                          @Value("${coolsms.api-secret}") String apiSecret,
                          @Value("${coolsms.sender}") String sender) {
        this.messageService = new DefaultMessageService(apiKey, apiSecret, "https://api.coolsms.co.kr");
        this.sender = sender;
    }

    /**
     * 단일 SMS를 전송합니다.
     *
     * @param to   수신자 번호
     * @param text 전송할 메시지 내용
     * @return 전송 성공 여부 (실패 원인은 로그)
     */
    public boolean sendSms(String to, String text) {
        Message message = new Message();
        message.setFrom(sender); // 인증된 발신번호
        message.setTo(to);
        message.setText(text);

        try {
            SingleMessageSentResponse response = this.messageService.sendOne(new SingleMessageSendingRequest(message));
            log.info("CoolSMS 전송 완료: messageId={}", response.getMessageId());
            return true;
        } catch (Exception e) {
            log.error("CoolSMS 전송 실패: {}", e.getClass().getSimpleName()); // 메시지에 번호가 들어갈 수 있어 남기지 않는다
            return false;
        }
    }

    /**
     * 관심 제품 등록 완료 알림 SMS를 전송합니다.
     *
     * @param to          수신자 번호
     * @param productName 등록된 제품 이름
     * @param productUrl  등록된 제품 URL
     */
    public boolean sendRegistrationAlert(String to, String productName, String productUrl) {
        String messageContent = String.format(
                "관심 제품 등록 완료\n제품: %s\n제품 URL: %s",
                productName, productUrl);
        return sendSms(to, messageContent);
    }

    /**
     * 재고 상태 변경 알림 SMS를 전송합니다.
     *
     * @param to          수신자 번호
     * @param productName 변경된 제품 이름
     * @param productUrl  변경된 제품 URL
     * @param stockStatus 현재 재고 상태 (예: '재고 있음', '재고 없음')
     */
    public boolean sendStockChangeAlert(String to, String productName, String productUrl, String stockStatus) {
        String messageContent = String.format(
                "재고 상태 변경 알림\n제품: %s\n제품 URL: %s\n현재 재고 상태: %s",
                productName, productUrl, stockStatus);
        return sendSms(to, messageContent);
    }

    /**
     * 알림 유형에 따라 SMS 메시지를 생성하고 전송합니다.
     *
     * @param notificationType 알림 유형
     * @param to               수신자 번호
     * @param productName      제품 이름
     * @param productUrl       제품 URL
     * @param stockStatus      재고 상태 (재고 변경 알림인 경우 사용, 등록 알림이면 빈 문자열)
     */
    public boolean sendSmsNotification(NotificationType notificationType, String to, String productName, String productUrl, String stockStatus) {
        return switch (notificationType) {
            case STOCK_CHANGE -> sendStockChangeAlert(to, productName, productUrl, stockStatus);
            case TARGET_PRICE -> sendSms(to, String.format(
                    "목표가 도달 알림\n제품: %s\n제품 URL: %s\n현재 가격: %s", productName, productUrl, stockStatus));
            case RESTOCK_AT_TARGET -> sendSms(to, String.format(
                    "목표가 이하로 다시 들어왔습니다\n제품: %s\n제품 URL: %s\n현재 가격: %s", productName, productUrl, stockStatus));
            case REGISTRATION -> sendRegistrationAlert(to, productName, productUrl);
        };
    }
}
