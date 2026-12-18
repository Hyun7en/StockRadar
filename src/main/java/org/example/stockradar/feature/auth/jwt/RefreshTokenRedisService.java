package org.example.stockradar.feature.auth.jwt;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Set;

/**
 * SESSION_ID(랜덤 UUID, HttpOnly 쿠키) → memberId 매핑을 Redis에 저장.
 * SESSION_ID 자체가 refresh token 역할을 하며, 로그아웃 시 삭제로 즉시 무효화됨.
 * 회원별 세션 목록(MEMBER_SESSIONS:<memberId>)도 함께 두어 비밀번호 재설정 때 모든 기기를 끊는다 (#111).
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenRedisService {

    private static final String SESSION = "SESSION:";
    private static final String MEMBER_SESSIONS = "MEMBER_SESSIONS:";

    private final RedisTemplate<String, String> redisTemplate;

    public void saveSession(String sessionId, String memberId, long validityMillis) {
        Duration ttl = Duration.ofMillis(validityMillis);
        redisTemplate.opsForValue().set(SESSION + sessionId, memberId, ttl);
        // 목록은 마지막 로그인만큼 산다. 이미 만료된 세션 ID가 남아 있어도 지울 때 없는 키라 문제없다
        redisTemplate.opsForSet().add(MEMBER_SESSIONS + memberId, sessionId);
        redisTemplate.expire(MEMBER_SESSIONS + memberId, ttl);
    }

    public String getMemberId(String sessionId) {
        return redisTemplate.opsForValue().get(SESSION + sessionId);
    }

    public void deleteRefreshToken(String sessionId) {
        String memberId = redisTemplate.opsForValue().getAndDelete(SESSION + sessionId);
        if (memberId != null) {
            redisTemplate.opsForSet().remove(MEMBER_SESSIONS + memberId, sessionId);
        }
    }

    /** 이 회원의 모든 세션을 끊는다. 이미 발급된 ACCESS_TOKEN(무상태 JWT)은 만료(30분)까지 남는다 */
    public void deleteAllSessions(String memberId) {
        Set<String> sessionIds = redisTemplate.opsForSet().members(MEMBER_SESSIONS + memberId);
        if (sessionIds != null && !sessionIds.isEmpty()) {
            redisTemplate.delete(sessionIds.stream().map(id -> SESSION + id).toList());
        }
        redisTemplate.delete(MEMBER_SESSIONS + memberId);
    }
}
