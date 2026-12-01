package org.example.stockradar.feature.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.dto.NotificationEvent;
import org.example.stockradar.feature.notification.entity.NotificationChannel;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationDispatcherService {

    private final EmailQueueService emailQueueService;
    private final SmsQueueService smsQueueService;
    private final DiscordQueueService discordQueueService;
    private final WebPushService webPushService;
    private final MemberRepository memberRepository;
    private final NotificationLogService notificationLogService;


    public void dispatchNotification(NotificationEvent event) {
        // Kafka 메시지에는 memberId만 오므로 연락처는 DB에서 조회해 채움
        Member member = memberRepository.findByMemberId(event.getMemberId());
        if (member == null) {
            log.warn("알림 대상 회원 없음: interestProductId={}", event.getInterestProductId());
            return;
        }
        // 수신자 정보: 이메일은 회원 아이디(이메일 형식일 때만), 전화번호와 Discord ID는 회원 정보 (#35)
        event.setEmailAddress(isEmail(member.getMemberId()) ? member.getMemberId() : null);
        event.setPhoneNumber(blankToNull(member.getMemberPhone()));
        event.setDiscordUserId(member.getDiscordUserId());
        event.setMemberCode(member.getMemberCode());

        List<NotificationChannel> channels = event.getChannels();

        // 채널 설정이 없으면 기본 EMAIL 채널로 처리
        if (channels == null || channels.isEmpty()) {
            channels = List.of(NotificationChannel.EMAIL);
        }

        // 각 채널별 알림 전송 처리 (모두 큐를 통해 비동기 처리)
        channels.parallelStream().forEach(channel -> {
            try {
                switch (channel) {
                    case SMS:
                        if (event.getPhoneNumber() == null) {
                            log.info("SMS 건너뜀: 회원 전화번호 없음 (interestProductId={})", event.getInterestProductId());
                            notificationLogService.recordFailed(event, NotificationChannel.SMS, "수신자 정보 없음: 회원 전화번호 없음");
                            break;
                        }
                        smsQueueService.enqueue(event);
                        break;
                    case EMAIL:
                        if (event.getEmailAddress() == null) {
                            log.info("이메일 건너뜀: 회원 아이디가 이메일 형식이 아님 (interestProductId={})", event.getInterestProductId());
                            notificationLogService.recordFailed(event, NotificationChannel.EMAIL, "수신자 정보 없음: 회원 아이디가 이메일 형식이 아님");
                            break;
                        }
                        emailQueueService.enqueue(event);
                        break;
                    case DISCORD:
                        if (event.getDiscordUserId() == null) {
                            log.info("Discord 건너뜀: Discord 계정 미연결 (interestProductId={})", event.getInterestProductId());
                            notificationLogService.recordFailed(event, NotificationChannel.DISCORD, "수신자 정보 없음: Discord 계정 미연결");
                            break;
                        }
                        discordQueueService.enqueue(event);
                        break;
                    case WEB_PUSH:
                        webPushService.sendWebPush(event.getInterestProductId(), event.getMessageContent());
                        break;
                    default:
                        log.warn("알 수 없는 알림 채널: {}", channel);
                        break;
                }
            } catch (Exception e) {
                log.error("{} 채널 전송 실패: {}", channel, e.getMessage());
                notificationLogService.recordFailed(event, channel, e.getMessage());
            }
        });
    }

    private static boolean isEmail(String value) {
        return value != null && value.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
