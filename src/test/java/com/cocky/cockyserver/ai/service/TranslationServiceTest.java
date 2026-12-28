package com.cocky.cockyserver.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cocky.cockyserver.ai.client.OpenAiClient;
import com.cocky.cockyserver.ai.client.OpenAiException;
import com.cocky.cockyserver.ai.config.AiProperties;
import com.cocky.cockyserver.ai.dto.TranslatedProblem;
import com.cocky.cockyserver.ai.port.TranslationFailedException;
import com.cocky.cockyserver.ai.prompt.PromptTemplates;
import com.cocky.cockyserver.global.i18n.ContentLang;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TranslationServiceTest {

    private static final String EXAMPLES = "\n\n## 예제 입력 1\n3\n사과 배 사과\n\n## 예제 출력 1\n없음";
    private static final String BODY = """
            과일 N개를 확인합니다. 답이 없으면 "없음"을 출력합니다.
            ## 입력
            첫째 줄에 N이 주어집니다.
            ## 출력
            답을 출력합니다.
            ## 제한 조건
            1 ≤ N ≤ 100,000""";
    private static final String GOOD = """
            果物をN個調べます。答えがなければ「없음」(なし)を出力します。
            ## 입력
            1行目にNが与えられます。
            ## 출력
            答えを出力します。
            ## 제한 조건
            1 ≤ N ≤ 100,000""";

    private final AiProperties props = new AiProperties(null, null, null, null, null, null);

    /** 호출할 때마다 다음 응답을 돌려주거나 예외를 던지고, 받은 프롬프트를 남긴다. */
    private static class ScriptedClient extends OpenAiClient {
        private final Deque<Object> script;
        private final List<String> prompts = new ArrayList<>();

        ScriptedClient(AiProperties props, Object... script) {
            super(props, new ObjectMapper());
            this.script = new ArrayDeque<>(List.of(script));
        }

        @Override
        public String chatJson(String model, String systemPrompt, String userPrompt) {
            prompts.add(userPrompt);
            Object next = script.pop();
            if (next instanceof RuntimeException e) {
                throw e;
            }
            return (String) next;
        }
    }

    private static String json(String title, String statement) throws Exception {
        return new ObjectMapper().writeValueAsString(Map.of("title", title, "statement", statement));
    }

    private TranslatedProblem translate(ScriptedClient client) {
        return new TranslationService(client, client, props).translateProblem("과일 찾기", BODY + EXAMPLES);
    }

    @Test
    void 지문만_번역하고_예제는_원문_그대로_붙인다() throws Exception {
        ScriptedClient client = new ScriptedClient(props, json("果物探し", GOOD));

        TranslatedProblem result = translate(client);

        assertThat(result.title()).isEqualTo("果物探し");
        assertThat(result.statement()).isEqualTo(GOOD + EXAMPLES);
        assertThat(client.prompts.get(0)).contains("<keep>\n없음\n</keep>").doesNotContain("예제 입력");
    }

    @Test
    void 출력_문구나_숫자나_섹션_제목이_바뀐_번역은_버리고_이유를_알려_다시_시킨다() throws Exception {
        for (String broken : List.of(
                GOOD.replace("「없음」(なし)", "「なし」"),
                GOOD.replace("100,000", "10,000"),
                GOOD.replace("## 입력", "## 入力"),
                GOOD + "\n## 예제 입력 1\n5",
                BODY)) {
            ScriptedClient client = new ScriptedClient(props, json("果物探し", broken), json("果物探し", GOOD));

            assertThat(translate(client).statement()).isEqualTo(GOOD + EXAMPLES);
            assertThat(client.prompts).hasSize(2);
            assertThat(client.prompts.get(1)).contains("직전 번역이 버려진 이유");
        }
    }

    @Test
    void 끝까지_맞지_않으면_실패로_끝낸다() throws Exception {
        String broken = json("果物探し", BODY);
        ScriptedClient client = new ScriptedClient(props, broken, broken, broken);

        assertThatThrownBy(() -> translate(client)).isInstanceOfSatisfying(TranslationFailedException.class,
                e -> assertThat(e.isRetryable()).isTrue());
        assertThat(client.prompts).hasSize(3);
    }

    @Test
    void 키_오류나_크레딧_소진이면_다시_부르지_않는다() {
        ScriptedClient client = new ScriptedClient(props, new OpenAiException("quota", null, false));

        assertThatThrownBy(() -> translate(client)).isInstanceOfSatisfying(TranslationFailedException.class,
                e -> assertThat(e.isRetryable()).isFalse());
        assertThat(client.prompts).hasSize(1);
    }

    @Test
    void 한_글자_출력_문구는_조사와_구분한다() {
        assertThat(TranslationService.koreanTerms("답이 있으면 예, 가장 큰 수가 없으면 아니오", "예\n가\n아니오"))
                .containsExactly("예", "아니오");
    }

    @Test
    void 예제에_없는_출력_문구도_따옴표로_감쌌으면_남긴다() {
        assertThat(TranslationService.koreanTerms("없으면 \"불가능\"을, 같으면 `무승부`를, 아니면 \"YES\"를 출력",
                "\n\n## 예제 입력 1\n1\n\n## 예제 출력 1\nYES")).containsExactly("불가능", "무승부");
    }

    @Test
    void 피드백은_항목명을_남긴_번역만_받는다() {
        String comment = "좋아요\n\n시간복잡도 효율: 최적입니다\n코드 가독성: 깔끔합니다";
        String good = "いいですね\n\n시간복잡도 효율: 最適です\n코드 가독성: すっきりしています";
        ScriptedClient ok = new ScriptedClient(props, "{\"comment\":\"" + good.replace("\n", "\\n") + "\"}");
        assertThat(new TranslationService(ok, ok, props).translateFeedback(comment)).isEqualTo(good);

        ScriptedClient broken = new ScriptedClient(props,
                "{\"comment\":\"" + good.replace("코드 가독성", "可読性").replace("\n", "\\n") + "\"}");
        assertThatThrownBy(() -> new TranslationService(broken, broken, props).translateFeedback(comment))
                .isInstanceOf(TranslationFailedException.class);
    }

    @Test
    void 일본어_총평_프롬프트는_한국어로_쓰라는_지시를_바꾼다() {
        assertThat(PromptTemplates.periodSystem(ContentLang.KO)).isEqualTo(PromptTemplates.PERIOD_SYSTEM);
        assertThat(PromptTemplates.periodSystem(ContentLang.JA)).contains("일본어(です・ます) 총평")
                .doesNotContain("한국어 총평");
    }
}
