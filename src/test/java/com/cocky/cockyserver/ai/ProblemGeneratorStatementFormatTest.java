package com.cocky.cockyserver.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cocky.cockyserver.ai.client.OpenAiClient;
import com.cocky.cockyserver.ai.config.AiProperties;
import com.cocky.cockyserver.ai.dto.Difficulty;
import com.cocky.cockyserver.ai.dto.GenerationItem;
import com.cocky.cockyserver.ai.dto.GenerationRequest;
import com.cocky.cockyserver.ai.dto.Language;
import com.cocky.cockyserver.ai.exec.DemoExecutor;
import com.cocky.cockyserver.ai.service.ProblemGeneratorService;
import com.cocky.cockyserver.ai.service.SimilarityChecker;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 지문은 입력·출력·제한 조건만 AI가 쓰고, 예제 섹션은 검증된 예제로 서버가 붙인다. */
class ProblemGeneratorStatementFormatTest {

    private static final String BODY = "두 수를 더하라.\n\n## 입력\na b\n\n## 출력\n합\n\n## 제한 조건\n작다";

    private final AiProperties props = new AiProperties(null, null, null, null, null, null);

    private static String json(String statement, List<Map<String, String>> examples) {
        return new ObjectMapper().valueToTree(Map.of(
                "title", "합", "statement", statement, "examples", examples, "answerCode", "print(3)")).toString();
    }

    private static final List<Map<String, String>> TWO_EXAMPLES = List.of(
            Map.of("input", "1 2", "output", "3"), Map.of("input", "10 20", "output", "30"));

    private static class FixedClient extends OpenAiClient {
        private final String response;
        int calls = 0;
        final List<String> difficultyPrompts = new ArrayList<>();

        FixedClient(AiProperties props, String response) {
            super(props, new ObjectMapper());
            this.response = response;
        }

        @Override
        public String chatJson(String model, String systemPrompt, String userPrompt) {
            calls++;
            return response;
        }

        @Override
        public String chatText(String model, String systemPrompt, String userPrompt) {
            difficultyPrompts.add(userPrompt);
            return "EASY";
        }
    }

    private GenerationItem generateOne(FixedClient client, List<String> pastStatements) {
        var request = new GenerationRequest(List.of(Language.PYTHON), List.of(Difficulty.EASY),
                "구현", "시뮬레이션", List.of(), pastStatements);
        return new ProblemGeneratorService(client, new DemoExecutor(), new SimilarityChecker(), props)
                .generate(request).items().get(0);
    }

    private GenerationItem generateOne(FixedClient client) {
        return generateOne(client, List.of());
    }

    @Test
    void 필수_제목이_빠지면_재시도_끝에_실패로_보고한다() {
        FixedClient client = new FixedClient(props,
                json("두 수를 더하라.\n\n## 입력\na b\n\n## 출력\n합", TWO_EXAMPLES));

        GenerationItem item = generateOne(client);

        assertFalse(item.success());
        assertTrue(item.failReason().contains("지문 형식 누락"), item.failReason());
        assertTrue(item.failReason().contains("제한 조건"), item.failReason());
        assertEquals(props.generation().maxAttempts(), client.calls);
    }

    @Test
    void 예제가_2개면_서버가_예제_입력_출력_1_2를_코드_블록_없이_붙인다() {
        FixedClient client = new FixedClient(props, json(BODY, TWO_EXAMPLES));

        GenerationItem item = generateOne(client);

        assertTrue(item.success());
        assertEquals(BODY
                + "\n\n## 예제 입력 1\n1 2\n\n## 예제 출력 1\n3"
                + "\n\n## 예제 입력 2\n10 20\n\n## 예제 출력 2\n30", item.problem().statement());
        assertEquals(2, item.problem().examples().size());
        assertEquals(1, client.calls);
    }

    @Test
    void AI가_예제를_코드_블록으로_감싸_써도_제거하고_서버_예제만_남는다() {
        String fenced = BODY + "\n\n## 예제 입력 1\n```\n1 2\n```\n\n## 예제 출력 1\n```\n3\n```";
        FixedClient client = new FixedClient(props, json(fenced, List.of(Map.of("input", "1 2", "output", "3"))));

        GenerationItem item = generateOne(client);

        assertTrue(item.success());
        assertFalse(item.problem().statement().contains("```"), item.problem().statement());
        assertEquals(BODY + "\n\n## 예제 입력 1\n1 2\n\n## 예제 출력 1\n3", item.problem().statement());
    }

    @Test
    void 난이도_확인은_예제를_붙이기_전_지문으로_한다() {
        FixedClient client = new FixedClient(props, json(BODY, TWO_EXAMPLES));

        generateOne(client);

        assertEquals(1, client.difficultyPrompts.size());
        assertFalse(client.difficultyPrompts.get(0).contains("예제 입력"), client.difficultyPrompts.get(0));
    }

    @Test
    void 유사도_검사는_AI가_쓴_예제_섹션을_제거한_지문으로_한다() {
        // 과거 지문과 본문이 같고 AI가 예제 섹션만 덧붙인 경우 — 예제를 지우고 비교하므로 중복이어야 한다.
        String past = BODY + "\n\n## 예제 입력 1\n99 99\n\n## 예제 출력 1\n198";
        FixedClient client = new FixedClient(props, json(BODY + "\n\n## 예제 입력 1\n```\n1 2\n```", TWO_EXAMPLES));

        GenerationItem item = generateOne(client, List.of(BODY));

        assertFalse(item.success());
        assertTrue(item.failReason().contains("유사도"), item.failReason());
    }
}
