package com.cocky.cockyserver.ai.prompt;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.ai.dto.ExampleIo;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatementFormatTest {

    private static final String BODY = """
            두 수의 합을 구하라.

            ## 입력
            a b

            ## 출력
            합

            ## 제한 조건
            1 <= a, b <= 100""";

    @Test
    void 입력_출력_제한조건이_모두_있으면_통과() {
        assertThat(StatementFormat.missingSections(BODY)).isEmpty();
    }

    @Test
    void 제목이_빠지면_누락으로_보고하고_예제_제목은_더이상_필수가_아니다() {
        assertThat(StatementFormat.missingSections(BODY.replace("## 제한 조건\n1 <= a, b <= 100", "")))
                .containsExactly("제한 조건");
        assertThat(StatementFormat.REQUIRED_SECTIONS).containsExactly("입력", "출력", "제한 조건");
    }

    @Test
    void 본문_속_입력_문장은_제목으로_인정하지_않는다() {
        assertThat(StatementFormat.missingSections("입력은 정수 두 개이고 출력은 합이다. 제한 조건 없음"))
                .isEqualTo(List.of("입력", "출력", "제한 조건"));
    }

    @Test
    void 굵은_글씨_제목도_인정() {
        assertThat(StatementFormat.missingSections("**입력**\na\n**출력**\nb\n**제한 조건**\nc")).isEmpty();
    }

    @Test
    void AI가_쓴_평문_예제_섹션을_제거한다() {
        String withExamples = BODY + "\n\n## 예제 입력 1\n1 2\n\n## 예제 출력 1\n3";

        assertThat(StatementFormat.stripExampleSections(withExamples)).isEqualTo(BODY);
    }

    @Test
    void AI가_코드_블록으로_감싼_예제도_펜스까지_통째로_제거한다() {
        String withFenced = BODY + "\n\n## 예제 입력 1\n```\n1 2\n# 주석처럼 보이는 줄\n```\n\n## 예제 출력 1\n```text\n3\n```\n";

        String stripped = StatementFormat.stripExampleSections(withFenced);

        assertThat(stripped).isEqualTo(BODY).doesNotContain("```");
    }

    @Test
    void 예제_섹션_뒤의_다른_섹션은_유지한다() {
        String s = "## 입력\na\n\n## 예제 입력 1\n1\n\n## 예제 출력 1\n2\n\n## 힌트\n천천히 풀어 보세요.";

        assertThat(StatementFormat.stripExampleSections(s)).isEqualTo("## 입력\na\n\n## 힌트\n천천히 풀어 보세요.");
    }

    @Test
    void 예제가_없는_지문은_그대로_둔다() {
        assertThat(StatementFormat.stripExampleSections(BODY + "\n")).isEqualTo(BODY);
    }

    @Test
    void 서버가_예제를_코드_블록_없이_값만_번호를_붙여_덧붙인다() {
        String result = StatementFormat.withExamples(BODY, List.of(
                new ExampleIo("1 2\n", "3\n"), new ExampleIo("10 20", "30")));

        assertThat(result).isEqualTo(BODY
                + "\n\n## 예제 입력 1\n1 2\n\n## 예제 출력 1\n3"
                + "\n\n## 예제 입력 2\n10 20\n\n## 예제 출력 2\n30");
        assertThat(result).doesNotContain("```");
    }
}
