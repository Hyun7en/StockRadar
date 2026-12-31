package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import net.dv8tion.jda.api.JDA;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * @author Hyun7en
 */

@Service
@RequiredArgsConstructor
public class DiscordService {

    /** 봇 토큰이 없으면 JDA 빈이 없다 (JdaConfig). 그때는 디스코드 발송만 실패하고 앱은 뜬다 */
    private final ObjectProvider<JDA> jda;

    /**
     * 알림 유형에 따라 Discord 메시지를 생성하고 전송합니다.
     *
     * @param notificationType 알림 유형
     * @param userId           디스코드 사용자 ID
     * @param productName      상품 이름
     * @param productUrl       상품 URL
     * @param stockStatus      재고 상태 (재고 변경 알림인 경우 사용, 등록 알림이면 빈 문자열)
     */
    public void sendDirectMessageNotification(NotificationType notificationType, String userId, String productName, String productUrl, String stockStatus) {
        String messageContent = switch (notificationType) {
            case STOCK_CHANGE -> stockChangeMessage(productName, productUrl, stockStatus);
            case TARGET_PRICE -> targetPriceMessage(productName, productUrl, stockStatus);
            case RESTOCK_AT_TARGET -> restockAtTargetMessage(productName, productUrl, stockStatus);
            case REGISTRATION -> registrationMessage(productName, productUrl);
        };
        sendDirectMessage(userId, messageContent);
    }

    /** 관심 상품 등록 완료 DM 내용 */
    static String registrationMessage(String productName, String productUrl) {
        return String.format("**관심 상품 등록 완료**\n상품: **%s**\nURL: <%s>", productName, productUrl);
    }

    /** 재고 상태 변경 DM 내용 (stockStatus 예: '재고 있음', '재고 없음') */
    static String stockChangeMessage(String productName, String productUrl, String stockStatus) {
        return String.format("**재고 상태 변경 알림**\n상품: **%s**\nURL: <%s>\n현재 재고: **%s**",
                productName, productUrl, stockStatus);
    }

    /** 목표가 도달 DM 내용 (priceText 예: '850,000원 (목표가 860,000원)') */
    static String targetPriceMessage(String productName, String productUrl, String priceText) {
        return String.format("**목표가 도달 알림**\n상품: **%s**\nURL: <%s>\n현재 가격: **%s**",
                productName, productUrl, priceText);
    }

    /** 목표가 이하로 다시 들어온 상품의 DM 내용 (priceText는 목표가 도달과 같다) */
    static String restockAtTargetMessage(String productName, String productUrl, String priceText) {
        return String.format("**목표가 이하로 다시 들어왔습니다**\n상품: **%s**\nURL: <%s>\n현재 가격: **%s**",
                productName, productUrl, priceText);
    }

    /**
     * 지정된 디스코드 사용자 ID로 DM(Direct Message)을 보낸다.
     * 발송 결과를 알아야 재시도·이력 기록을 할 수 있으므로 완료될 때까지 기다린다(complete). 실패하면 JDA 예외가 그대로 나간다.
     */
    public void sendDirectMessage(String userId, String messageContent) {
        JDA bot = jda.getIfAvailable();
        if (bot == null) {
            throw new BusinessException(ErrorCode.NOTIFICATION_SEND_FAILED, "디스코드 봇이 설정되지 않았습니다.");
        }
        bot.retrieveUserById(userId).complete()
                .openPrivateChannel().complete()
                .sendMessage(messageContent).complete();
    }
}
