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
import java.util.List;
import org.junit.jupiter.api.Test;

/** 지문에 필수 제목(예제 입력/출력 등)이 빠지면 저장 대신 생성 실패로 처리한다. */
class ProblemGeneratorStatementFormatTest {

    private final AiProperties props = new AiProperties(null, null, null, null, null, null);

    private static String json(String statement) {
        return new ObjectMapper().valueToTree(java.util.Map.of(
                "title", "합",
                "statement", statement,
                "examples", List.of(java.util.Map.of("input", "1 2", "output", "3")),
                "answerCode", "print(3)")).toString();
    }

    private static class FixedClient extends OpenAiClient {
        private final String response;
        int calls = 0;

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
            return "EASY";
        }
    }

    private GenerationItem generateOne(FixedClient client) {
        var request = new GenerationRequest(List.of(Language.PYTHON), List.of(Difficulty.EASY),
                "구현", "시뮬레이션", List.of(), List.of());
        return new ProblemGeneratorService(client, new DemoExecutor(), new SimilarityChecker(), props)
                .generate(request).items().get(0);
    }

    @Test
    void 예제_제목이_없으면_재시도_끝에_실패로_보고한다() {
        FixedClient client = new FixedClient(props,
                json("두 수를 더하라.\n\n## 입력\na b\n\n## 출력\n합\n\n## 제한 조건\n작다"));

        GenerationItem item = generateOne(client);

        assertFalse(item.success());
        assertTrue(item.failReason().contains("지문 형식 누락"), item.failReason());
        assertTrue(item.failReason().contains("예제 입력"), item.failReason());
        assertEquals(props.generation().maxAttempts(), client.calls);
    }

    @Test
    void 필수_제목이_모두_있으면_성공() {
        FixedClient client = new FixedClient(props, json(
                "두 수를 더하라.\n\n## 입력\na b\n\n## 출력\n합\n\n## 제한 조건\n작다\n\n"
                        + "## 예제 입력 1\n1 2\n\n## 예제 출력 1\n3"));

        assertTrue(generateOne(client).success());
        assertEquals(1, client.calls);
    }
}
