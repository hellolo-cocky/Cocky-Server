package com.cocky.cockyserver.ai.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 즉시 피드백. 3항목(각 최대 10.00) 합계 최대 30.00 + 개성 코멘트.
 *
 * @param items          평가 3항목.
 * @param personality    개성 코멘트.
 */
public record InstantFeedback(List<FeedbackItem> items, String personality) {

    /** 3항목 점수 합계(scale 2). */
    public BigDecimal total() {
        return items.stream()
                .map(FeedbackItem::score)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2);
    }

    /**
     * submission.feedback_comment(TEXT)에 저장할 문자열. DB 변경 없이 항목별 이유까지 남기려고
     * "한 줄 요약 + 빈 줄 + 항목명: 이유" 형태로 합친다. 항목 순서는 enum 선언 순서로 고정하고,
     * 비어 있는 부분(요약/항목 이유)은 건너뛴다. 오답(점수 0)이어도 이유는 남긴다.
     */
    public String toStoredComment() {
        Map<FeedbackCategory, String> comments = new java.util.EnumMap<>(FeedbackCategory.class);
        for (FeedbackItem item : items) {
            if (item.comment() != null && !item.comment().isBlank()) {
                comments.put(item.category(), item.comment().strip());
            }
        }
        StringBuilder sb = new StringBuilder();
        if (personality != null && !personality.isBlank()) {
            sb.append(personality.strip());
        }
        if (!comments.isEmpty()) {
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append(comments.entrySet().stream()
                    .map(e -> e.getKey().label() + ": " + e.getValue())
                    .collect(java.util.stream.Collectors.joining("\n")));
        }
        return sb.toString();
    }
}
