package org.example.stockradar.feature.auth.jwt;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * SESSION_ID(랜덤 UUID, HttpOnly 쿠키) → memberId 매핑을 Redis에 저장.
 * 요청마다 이 매핑으로 로그인한 회원을 찾으므로, 지우면 다음 요청부터 바로 로그아웃된다 (ADR 0019).
 * 회원별 세션 목록(MEMBER_SESSIONS:<memberId>)도 함께 두어 비밀번호 재설정 때 모든 기기를 끊는다 (#111).
 * "로그인 상태 유지"를 고른 세션만 오래 산다 (ADR 0016). 그 표시(SESSION_REMEMBER:<id>)는 30일 뒤 사라지고, 그때가 세션의 끝이다.
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenRedisService {

    private static final String SESSION = "SESSION:";
    private static final String REMEMBER = "SESSION_REMEMBER:";
    private static final String MEMBER_SESSIONS = "MEMBER_SESSIONS:";

    /** 유지를 고르지 않은 세션. 브라우저를 닫지 않아도 여기서 끝난다 */
    static final Duration SESSION_TTL = Duration.ofDays(1);
    /** 유지를 고른 세션. 쓰는 동안 다시 이만큼으로 늘어난다 */
    static final Duration REMEMBER_TTL = Duration.ofDays(14);
    /** 유지를 고른 세션도 처음 로그인부터 이만큼 지나면 다시 로그인한다 */
    static final Duration REMEMBER_MAX = Duration.ofDays(30);
    /** 요청마다 늘리지 않고, 늘어날 시간이 이만큼 쌓였을 때만 늘린다 */
    private static final Duration EXTEND_STEP = Duration.ofDays(1);

    private final RedisTemplate<String, String> redisTemplate;

    public void saveSession(String sessionId, String memberId, boolean remember) {
        redisTemplate.opsForValue().set(SESSION + sessionId, memberId, remember ? REMEMBER_TTL : SESSION_TTL);
        if (remember) {
            redisTemplate.opsForValue().set(REMEMBER + sessionId, "1", REMEMBER_MAX);
        }
        // 목록은 어느 세션보다도 오래 살아야 모든 기기를 끊을 수 있다. 이미 만료된 세션 ID가 남아 있어도 지울 때 없는 키라 문제없다
        redisTemplate.opsForSet().add(MEMBER_SESSIONS + memberId, sessionId);
        redisTemplate.expire(MEMBER_SESSIONS + memberId, REMEMBER_MAX);
    }

    /**
     * 유지를 고른 세션이면 다시 14일로 늘리고(처음 로그인부터 30일까지) 쿠키에 줄 수명을 돌려준다.
     * 요청마다 불러도 하루에 한 번만 늘린다. 고르지 않았거나 늘릴 때가 아니면 그대로 두고 null
     */
    public Duration extendIfRemembered(String sessionId) {
        Long untilMax = redisTemplate.getExpire(REMEMBER + sessionId, TimeUnit.MILLISECONDS);
        if (untilMax == null || untilMax <= 0) return null;
        Duration ttl = Duration.ofMillis(Math.min(REMEMBER_TTL.toMillis(), untilMax));
        Long left = redisTemplate.getExpire(SESSION + sessionId, TimeUnit.MILLISECONDS);
        if (left != null && ttl.minusMillis(left).compareTo(EXTEND_STEP) < 0) return null;
        redisTemplate.expire(SESSION + sessionId, ttl); // 그사이 로그아웃됐으면 없는 키라 되살아나지 않는다
        return ttl;
    }

    public String getMemberId(String sessionId) {
        return redisTemplate.opsForValue().get(SESSION + sessionId);
    }

    public void deleteRefreshToken(String sessionId) {
        String memberId = redisTemplate.opsForValue().getAndDelete(SESSION + sessionId);
        redisTemplate.delete(REMEMBER + sessionId);
        if (memberId != null) {
            redisTemplate.opsForSet().remove(MEMBER_SESSIONS + memberId, sessionId);
        }
    }

    /** 이 회원의 모든 세션을 끊는다 */
    public void deleteAllSessions(String memberId) {
        deleteOtherSessions(memberId, null);
    }

    /** 지금 쓰는 세션만 남기고 끊는다. currentSessionId가 null이면 모두 끊는다 (#166) */
    public void deleteOtherSessions(String memberId, String currentSessionId) {
        Set<String> sessionIds = redisTemplate.opsForSet().members(MEMBER_SESSIONS + memberId);
        if (sessionIds == null) return;
        List<String> others = sessionIds.stream().filter(id -> !id.equals(currentSessionId)).toList();
        if (others.isEmpty()) return;
        redisTemplate.delete(others.stream().flatMap(id -> Stream.of(SESSION + id, REMEMBER + id)).toList());
        redisTemplate.opsForSet().remove(MEMBER_SESSIONS + memberId, others.toArray());
    }
}
