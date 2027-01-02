package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.service.CoolsmsService;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.stereotype.Service;

/**
 * 알림 한 건을 한 채널로 보내고 결과를 notification_log에 남긴다.
 * Kafka 메시지에는 연락처가 없으므로(memberId만) 회원 정보를 조회해 채운다.
 * - 알림 유형이 없으면 어떤 내용을 보낼지 알 수 없으므로 보내지 않고 예외를 던진다 (재시도 없이 DLQ로 간다, #309).
 * - 이미 보낸 이벤트면 다시 보내지 않는다 (ADR 0031).
 * - 수신자 정보가 없으면 FAILED만 남기고 끝낸다 (재시도해도 같다).
 * - 발송에 실패하면 예외를 던져 컨테이너의 재시도·DLQ에 맡긴다. 최종 실패는 recordFailure로 FAILED를 남긴다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationDeliveryService {

    private final MemberRepository memberRepository;
    private final NotificationMailService notificationMailService;
    private final CoolsmsService coolsmsService;
    private final DiscordService discordService;
    private final NotificationLogService notificationLogService;

    public void deliver(NotificationChannel channel, NotificationEvent message) {
        if (message.notificationType() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "알림 유형이 없는 메시지입니다.");
        }
        NotificationEvent event = withRecipient(message);
        if (event == null) {
            log.warn("알림 대상 회원 없음: channel={}, interestProductId={}", channel, message.interestProductId());
            return;
        }
        String missing = missingRecipient(channel, event);
        if (missing != null) {
            log.info("{} 건너뜀: {} (interestProductId={})", channel, missing, event.interestProductId());
            notificationLogService.recordFailed(event, channel, "수신자 정보 없음: " + missing);
            return;
        }

        if (!notificationLogService.start(event, channel)) {
            log.info("{} 건너뜀: 이미 보낸 이벤트 (eventId={})", channel, event.eventId());
            return;
        }

        switch (channel) {
            case EMAIL -> {
                if (!notificationMailService.sendEmailNotification(event.emailAddress(), event.notificationType(),
                        event.productName(), event.productUrl(), event.stockStatus())) {
                    throw new BusinessException(ErrorCode.NOTIFICATION_SEND_FAILED, "메일 서버 전송 실패");
                }
            }
            case SMS -> {
                if (!coolsmsService.sendSmsNotification(event.notificationType(), event.phoneNumber(),
                        event.productName(), event.productUrl(), event.stockStatus())) {
                    throw new BusinessException(ErrorCode.NOTIFICATION_SEND_FAILED, "SMS 전송 실패");
                }
            }
            case DISCORD -> discordService.sendDirectMessageNotification(event.notificationType(), event.discordUserId(),
                    event.productName(), event.productUrl(), event.stockStatus());
            default -> {
                log.warn("발송 수단이 없는 채널: {}", channel);
                return;
            }
        }
        log.info("{} 전송 완료: interestProductId={}", channel, event.interestProductId());
        try {
            notificationLogService.recordSent(event, channel);
        } catch (RuntimeException e) {
            // 이미 나갔으므로 던지지 않는다. 던지면 컨테이너가 재시도해 같은 알림이 또 나간다 (#311)
            log.error("{} 발송 이력 저장 실패: eventId={}, interestProductId={}", channel, event.eventId(), event.interestProductId(), e);
        }
    }

    /** 재시도를 모두 실패해 DLQ로 보낼 때 FAILED를 남긴다 */
    public void recordFailure(NotificationChannel channel, NotificationEvent event, String reason) {
        NotificationEvent filled = withRecipient(event);
        notificationLogService.recordFailed(filled != null ? filled : event, channel, reason);
    }

    /** 회원 연락처와 회원 번호를 채운 알림. 회원이 없으면 null */
    private NotificationEvent withRecipient(NotificationEvent event) {
        Member member = memberRepository.findByMemberId(event.memberId());
        if (member == null) {
            return null;
        }
        // 수신자 정보: 이메일은 회원 아이디(이메일 형식일 때만), 전화번호와 Discord ID는 회원 정보 (#35)
        return event.toBuilder()
                .emailAddress(isEmail(member.getMemberId()) ? member.getMemberId() : null)
                .phoneNumber(blankToNull(member.getMemberPhone()))
                .discordUserId(member.getDiscordUserId())
                .memberCode(member.getMemberCode())
                .build();
    }

    private static String missingRecipient(NotificationChannel channel, NotificationEvent event) {
        return switch (channel) {
            case EMAIL -> event.emailAddress() == null ? "회원 아이디가 이메일 형식이 아님" : null;
            case SMS -> event.phoneNumber() == null ? "회원 전화번호 없음" : null;
            case DISCORD -> event.discordUserId() == null ? "Discord 계정 미연결" : null;
            default -> null;
        };
    }

    private static boolean isEmail(String value) {
        return value != null && value.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
