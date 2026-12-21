package com.cocky.cockyserver.domain.feedback.service;

import com.cocky.cockyserver.ai.dto.PeriodFeedback;
import com.cocky.cockyserver.ai.dto.PeriodStats;
import com.cocky.cockyserver.domain.feedback.FeedbackPeriod;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI 기간 총평 메모리 캐시(Redis 미사용). 키가 userId + period + 통계 전체라 같은 사용자가 통계가 안 바뀐 채
 * 다시 조회하면 OpenAI를 다시 부르지 않는다. 통계가 바뀌면(새 제출, 기간 전환) 키가 달라져 자연히 무효화된다.
 * 크기 제한을 넘으면 가장 오래 안 쓴 항목부터 버린다(LRU). 인스턴스 로컬이라 재시작·다중 인스턴스에서는 공유되지 않는다.
 */
final class PeriodFeedbackCache {

    record Key(Long userId, FeedbackPeriod period, PeriodStats stats) {
    }

    private final Map<Key, PeriodFeedback> entries;

    PeriodFeedbackCache(int maxEntries) {
        this.entries = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Key, PeriodFeedback> eldest) {
                return size() > maxEntries;
            }
        };
    }

    synchronized PeriodFeedback get(Key key) {
        return entries.get(key);
    }

    synchronized void put(Key key, PeriodFeedback feedback) {
        entries.put(key, feedback);
    }

    synchronized int size() {
        return entries.size();
    }
}
