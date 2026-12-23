package org.example.stockradar.global.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Redis 고정 윈도우 카운터 기반의 단순 rate limiter.
 * SMS 발송, 아이디 찾기, 로그인 실패 등 남용 가능한 엔드포인트 보호용.
 */
@Component
@RequiredArgsConstructor
public class RedisRateLimiter {

    /*
     * 만료가 없는 키(PTTL = -1)는 횟수를 올린 뒤 만료를 걸지 못하고 남은 것이라 지난 윈도우로 보고 지운다 (#207).
     * 스크립트는 Redis에서 한 번에 실행되므로 증가와 만료 사이에 끊기지 않는다.
     */
    private static final RedisScript<Long> ACQUIRE = RedisScript.of("""
            if redis.call('PTTL', KEYS[1]) == -1 then redis.call('DEL', KEYS[1]) end
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            return count
            """, Long.class);

    private static final RedisScript<Long> CURRENT = RedisScript.of("""
            if redis.call('PTTL', KEYS[1]) == -1 then redis.call('DEL', KEYS[1]) return 0 end
            return tonumber(redis.call('GET', KEYS[1]) or '0')
            """, Long.class);

    private final RedisTemplate<String, String> redisTemplate;

    /** 호출 1회를 기록하고, 윈도우 내 허용 횟수 이내면 true. 만료는 윈도우의 첫 호출에만 건다 */
    public boolean tryAcquire(String key, int limit, Duration window) {
        Long count = redisTemplate.execute(ACQUIRE, List.of("RATE:" + key), String.valueOf(window.toMillis()));
        return count != null && count <= limit;
    }

    /** 기록 없이 현재 횟수가 한도를 넘었는지만 확인 */
    public boolean isBlocked(String key, int limit) {
        Long count = redisTemplate.execute(CURRENT, List.of("RATE:" + key));
        return count != null && count >= limit;
    }

    public void reset(String key) {
        redisTemplate.delete("RATE:" + key);
    }
}
