package com.cocky.cockyserver.ai.prompt;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.ai.dto.Difficulty;
import com.cocky.cockyserver.ai.dto.FeedbackCategory;
import com.cocky.cockyserver.ai.dto.FeedbackItem;
import com.cocky.cockyserver.ai.dto.InstantFeedback;
import com.cocky.cockyserver.ai.dto.Language;
import com.cocky.cockyserver.ai.dto.Period;
import com.cocky.cockyserver.ai.dto.PeriodStats;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PromptTemplatesTest {

    @Test
    void 즉시_피드백_프롬프트에_채점_기준과_감점_이유_규칙이_있다() {
        String p = PromptTemplates.INSTANT_SYSTEM;

        assertThat(p).contains("10점", "감점 이유를 반드시", "6~8점", "5점 이하",
                "짧다는 이유로 감점하지 않는다", "특별한 기법이", "하드코딩");
    }

    @Test
    void 즉시_피드백_프롬프트는_정답_코드_금지_규칙을_유지한다() {
        String p = PromptTemplates.INSTANT_SYSTEM;

        assertThat(p).contains("정답 코드, 수정된 코드, 코드 조각, 코드 블록(```)을 절대 쓰지 않는다");
        assertThat(p).contains("정답이나 완성된 풀이를 알려주지 말고");
    }

    @Test
    void 기간_총평_프롬프트는_학생_한_명에게_말하고_티어_이름과_제출_푼문제_구분을_지시한다() {
        String p = PromptTemplates.PERIOD_SYSTEM;

        assertThat(p).contains("학생 한 명", "\"학생들\"", "\"여러분\"");
        assertThat(p).contains("Bronze", "Normal", "Gold");
        assertThat(p).contains("제출 수", "푼 문제 수");
    }

    @Test
    void 기간_총평_입력은_제출_수와_푼_문제_수를_구분하고_난이도를_티어_이름으로_바꾼다() {
        Map<Difficulty, Integer> difficulty = new LinkedHashMap<>();
        difficulty.put(Difficulty.EASY, 2);
        difficulty.put(Difficulty.NORMAL, 1);
        difficulty.put(Difficulty.HARD, 1);
        var stats = new PeriodStats(Map.of(Language.PYTHON, 4), difficulty, Map.of("WA", 3), 7, 4, null);

        String user = PromptTemplates.periodUser(Period.WEEKLY, stats);

        assertThat(user).contains("제출 수(정답·오답 전체): 7", "푼 문제 수(AC, 중복 없음): 4");
        assertThat(user).contains("Bronze=2", "Normal=1", "Gold=1");
        assertThat(user).doesNotContain("EASY", "HARD");
    }

    @Test
    void 항목별_이유는_요약_빈줄_항목명_이유_순서로_합쳐_저장된다() {
        var fb = new InstantFeedback(List.of(
                new FeedbackItem(FeedbackCategory.ORIGINALITY, new BigDecimal("10.00"), "문제에 잘 맞는 접근"),
                new FeedbackItem(FeedbackCategory.TIME, new BigDecimal("7.00"), "이중 반복문이 불필요"),
                new FeedbackItem(FeedbackCategory.READABILITY, new BigDecimal("9.00"), "변수명이 명확")),
                "꼼꼼한 분석가");

        assertThat(fb.toStoredComment()).isEqualTo("""
                꼼꼼한 분석가

                시간복잡도 효율: 이중 반복문이 불필요
                코드 가독성: 변수명이 명확
                풀이 독창성: 문제에 잘 맞는 접근""");
    }

    @Test
    void 요약이나_이유가_비어_있으면_해당_부분은_건너뛴다() {
        var onlyItems = new InstantFeedback(List.of(
                new FeedbackItem(FeedbackCategory.TIME, BigDecimal.ZERO, "시간 초과 위험"),
                new FeedbackItem(FeedbackCategory.READABILITY, BigDecimal.ZERO, " ")), " ");

        assertThat(onlyItems.toStoredComment()).isEqualTo("시간복잡도 효율: 시간 초과 위험");
    }
}
