package org.example.stockradar.feature.product.rtx4060Ti.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 캐시 모니터링 통계 (/monitoring).
 * 카운터를 올리던 시나리오3 조회 메서드는 어떤 엔드포인트에서도 호출되지 않아 제거했다.
 */
@Service
@Slf4j
public class Rtx4060TiStockCacheTestService {

    // 캐시 히트/미스 카운터
    private final AtomicInteger cacheHits = new AtomicInteger(0);
    private final AtomicInteger cacheMisses = new AtomicInteger(0);
    private final AtomicInteger totalRedisOperations = new AtomicInteger(0);
    private final AtomicInteger totalDbOperations = new AtomicInteger(0);

    // 통계 조회용 메서드
    public Map<String, Object> getCacheStats() {
        Map<String, Object> stats = new HashMap<>();
        int hits = cacheHits.get();
        int misses = cacheMisses.get();
        int total = hits + misses;

        stats.put("cacheHits", hits);
        stats.put("cacheMisses", misses);
        stats.put("totalRequests", total);
        stats.put("hitRatio", total > 0 ? (double)hits / total * 100 : 0);
        stats.put("redisOperations", totalRedisOperations.get());
        stats.put("dbOperations", totalDbOperations.get());

        return stats;
    }

    // 통계 초기화 메서드
    public void resetStats() {
        cacheHits.set(0);
        cacheMisses.set(0);
        totalRedisOperations.set(0);
        totalDbOperations.set(0);
    }
}
