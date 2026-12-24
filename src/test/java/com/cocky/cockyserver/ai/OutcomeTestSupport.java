package com.cocky.cockyserver.ai;

import com.cocky.cockyserver.ai.dto.FeedbackItem;
import com.cocky.cockyserver.ai.dto.GeneratedProblem;
import com.cocky.cockyserver.ai.dto.GenerationItem;
import com.cocky.cockyserver.ai.dto.GenerationOutcome;
import com.cocky.cockyserver.ai.dto.InstantFeedback;
import java.math.BigDecimal;
import java.util.List;

/** 운영 코드에서는 쓰지 않고 테스트에서만 필요한 결과 조회 헬퍼. */
final class OutcomeTestSupport {

    private OutcomeTestSupport() {
    }

    static List<GeneratedProblem> problems(GenerationOutcome outcome) {
        return outcome.items().stream().filter(GenerationItem::success).map(GenerationItem::problem).toList();
    }

    static List<GenerationItem> failures(GenerationOutcome outcome) {
        return outcome.items().stream().filter(i -> !i.success()).toList();
    }

    static boolean complete(GenerationOutcome outcome) {
        return outcome.items().stream().allMatch(GenerationItem::success);
    }

    /** 3항목 점수 합계(scale 2). */
    static BigDecimal total(InstantFeedback feedback) {
        return feedback.items().stream()
                .map(FeedbackItem::score)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2);
    }
}
