package com.cocky.cockyserver.domain.feedback.service;

import com.cocky.cockyserver.ai.dto.PeriodFeedback;
import com.cocky.cockyserver.domain.feedback.FeedbackPeriod;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * AI 기간 총평 메모리 캐시(Redis 미사용). 키는 userId + period + 언어이고 항목은 TTL(기본 30분) 동안만 유효하다.
 * 통계가 바뀔 때마다 AI를 다시 부르지 않도록 통계는 키에 넣지 않는다 — 제출 직후엔 총평이 최대 TTL만큼
 * 이전 통계 기준일 수 있지만 통계 숫자 자체는 항상 실시간이다.
 * 크기 제한을 넘으면 가장 오래 안 쓴 항목부터 버린다(LRU). 인스턴스 로컬이라 재시작·다중 인스턴스에서는 공유되지 않는다.
 */
final class PeriodFeedbackCache {

    record Key(Long userId, FeedbackPeriod period, ContentLang lang) {
    }

    private record Entry(PeriodFeedback feedback, long storedAtMillis) {
    }

    private final Map<Key, Entry> entries;
    private final long ttlMillis;
    private final LongSupplier nowMillis;

    PeriodFeedbackCache(int maxEntries) {
        this(maxEntries, 30 * 60 * 1000L, System::currentTimeMillis);
    }

    PeriodFeedbackCache(int maxEntries, long ttlMillis, LongSupplier nowMillis) {
        this.ttlMillis = ttlMillis;
        this.nowMillis = nowMillis;
        this.entries = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Key, Entry> eldest) {
                return size() > maxEntries;
            }
        };
    }

    synchronized PeriodFeedback get(Key key) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return null;
        }
        if (nowMillis.getAsLong() - entry.storedAtMillis() >= ttlMillis) {
            entries.remove(key);
            return null;
        }
        return entry.feedback();
    }

    synchronized void put(Key key, PeriodFeedback feedback) {
        entries.put(key, new Entry(feedback, nowMillis.getAsLong()));
    }

    synchronized int size() {
        return entries.size();
    }
}
