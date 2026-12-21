package com.cocky.cockyserver.ai.prompt;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class StatementFormatTest {

    private static final String FULL = """
            두 수의 합을 구하라.

            ## 입력
            a b

            ## 출력
            합

            ## 제한 조건
            1 <= a, b <= 100

            ## 예제 입력 1
            1 2

            ## 예제 출력 1
            3
            """;

    @Test
    void 모든_섹션이_있으면_통과() {
        assertThat(StatementFormat.missingSections(FULL)).isEmpty();
    }

    @Test
    void 예제_제목이_없으면_누락으로_보고() {
        String noExamples = FULL.substring(0, FULL.indexOf("## 예제 입력"));
        assertThat(StatementFormat.missingSections(noExamples)).containsExactly("예제 입력", "예제 출력");
    }

    @Test
    void 본문_속_입력_문장은_제목으로_인정하지_않는다() {
        assertThat(StatementFormat.missingSections("입력은 정수 두 개이고 출력은 합이다. 예제 입력 예제 출력 제한 조건"))
                .isEqualTo(List.of("입력", "출력", "제한 조건", "예제 입력", "예제 출력"));
    }

    @Test
    void 굵은_글씨_제목도_인정() {
        String bold = FULL.replace("## ", "**").replaceAll("(?m)^\\*\\*(.*)$", "**$1**");
        assertThat(StatementFormat.missingSections(bold)).isEmpty();
    }

    @Test
    void 예제_입력_제목이_있어도_입력_제목이_없으면_입력만_누락() {
        assertThat(StatementFormat.missingSections(FULL.replace("## 입력\na b\n", "")))
                .containsExactly("입력");
    }
}
