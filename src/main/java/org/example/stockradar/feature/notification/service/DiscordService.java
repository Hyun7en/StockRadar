package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import net.dv8tion.jda.api.JDA;
import org.springframework.stereotype.Service;

import java.util.function.Consumer;

/**
 * @author Hyun7en
 */

@Service
@RequiredArgsConstructor
public class DiscordService {

    private final JDA jda;

    /**
     * 알림 유형에 따라 Discord 메시지를 생성하고 전송합니다.
     *
     * @param notificationType 알림 유형 ("stockChange" 또는 "registration")
     * @param userId           디스코드 사용자 ID
     * @param productName      상품 이름
     * @param productUrl       상품 URL
     * @param stockStatus      재고 상태 (stockChange인 경우 사용, registration이면 빈 문자열)
     * @param onSuccess        전송 성공 시 (JDA 콜백 스레드에서 호출)
     * @param onFailure        전송 실패 시 오류 메시지와 함께 호출
     */
    public void sendDirectMessageNotification(String notificationType, String userId, String productName, String productUrl, String stockStatus,
                                              Runnable onSuccess, Consumer<String> onFailure) {
        String messageContent = "stockChange".equalsIgnoreCase(notificationType)
                ? stockChangeMessage(productName, productUrl, stockStatus)
                : registrationMessage(productName, productUrl);
        sendDirectMessage(userId, messageContent, onSuccess, onFailure);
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

    /**
     * 지정된 디스코드 사용자 ID로 DM(Direct Message)을 전송합니다.
     * JDA 요청은 비동기라 결과는 onSuccess / onFailure 콜백으로 알린다.
     */
    public void sendDirectMessage(String userId, String messageContent, Runnable onSuccess, Consumer<String> onFailure) {
        jda.retrieveUserById(userId).queue(
                user -> user.openPrivateChannel().queue(
                        privateChannel -> privateChannel.sendMessage(messageContent).queue(
                                success -> onSuccess.run(),
                                error -> onFailure.accept("DM 전송 실패: " + error.getMessage())
                        ),
                        error -> onFailure.accept("DM 채널 열기 실패: " + error.getMessage())
                ),
                error -> onFailure.accept("Discord 사용자 조회 실패: " + error.getMessage())
        );
    }
}
