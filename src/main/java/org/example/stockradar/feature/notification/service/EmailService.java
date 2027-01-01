package org.example.stockradar.feature.notification.service;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.notification.entity.NotificationType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

/**
 * @author Hyun7en
 */

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailService {

    private final JavaMailSender mailSender;
    private final SpringTemplateEngine templateEngine; // Thymeleaf Template Engine

    /**
     * Thymeleaf 템플릿 엔진을 사용하여 이메일 콘텐츠를 생성합니다.
     *
     * @param notificationType 알림 유형
     * @param productName      제품 이름
     * @param interestProductUrl 등록된 제품 URL
     * @param stockStatus      재고 상태 (재고 변경 알림인 경우 사용, 등록 알림일 경우 빈 문자열)
     * @return 최종 이메일 본문 (HTML)
     */
    public String generateEmailContent(NotificationType notificationType, String productName, String interestProductUrl, String stockStatus) {
        Context context = new Context();
        // 템플릿 내에서 조건부 처리를 위해 notificationType 변수를 사용합니다.
        context.setVariable("notificationType", notificationType);
        context.setVariable("productName", productName);
        context.setVariable("interestProductUrl", interestProductUrl);
        context.setVariable("stockStatus", stockStatus);
        // 템플릿 파일 이름은 resources/templates/email-template.html 을 기준으로 합니다.
        return templateEngine.process("email-template/email-template", context);
    }

    /**
     * HTML 포맷의 이메일을 전송합니다.
     *
     * @param to          수신자 이메일 주소
     * @param subject     이메일 제목
     * @param htmlContent 이메일 본문 (HTML)
     * @return 전송 성공 여부 (실패 원인은 로그)
     */
    public boolean sendHtmlEmail(String to, String subject, String htmlContent) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlContent, true);
            mailSender.send(message);
            return true;
        } catch (Exception e) {
            log.error("HTML 이메일 전송 실패: {}", e.getClass().getSimpleName()); // 메시지에 주소가 들어갈 수 있어 남기지 않는다
            return false;
        }
    }

    /**
     * 알림 유형에 따라 이메일 콘텐츠를 생성하고 전송합니다.
     *
     * @param to                수신자 이메일 주소
     * @param notificationType  알림 유형
     * @param productName       제품 이름
     * @param interestProductUrl 등록된 제품 URL
     * @param stockStatus       재고 상태 (재고 변경 알림인 경우 사용, 등록 알림일 경우 빈 문자열)
     * @return 전송 성공 여부
     */
    public boolean sendEmailNotification(String to, NotificationType notificationType, String productName, String interestProductUrl, String stockStatus) {
        String htmlContent = generateEmailContent(notificationType, productName, interestProductUrl, stockStatus);
        return sendHtmlEmail(to, subject(notificationType, productName, stockStatus), htmlContent);
    }

    /** 받은편지함에서 열지 않고도 알아보게 알림 종류와 제품을 제목에 넣는다 (#220) */
    static String subject(NotificationType notificationType, String productName, String stockStatus) {
        return switch (notificationType) {
            case STOCK_CHANGE -> String.format("[StockRadar] 재고 변경: %s · %s", productName, stockStatus);
            case TARGET_PRICE -> String.format("[StockRadar] 목표가 도달: %s · %s", productName, stockStatus);
            case RESTOCK_AT_TARGET -> String.format("[StockRadar] 목표가 이하로 재입고: %s · %s", productName, stockStatus);
            case REGISTRATION -> "[StockRadar] 관심 제품 등록: " + productName;
        };
    }
}
