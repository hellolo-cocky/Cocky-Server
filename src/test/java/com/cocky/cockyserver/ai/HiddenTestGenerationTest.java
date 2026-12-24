package com.cocky.cockyserver.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cocky.cockyserver.ai.client.OpenAiClient;
import com.cocky.cockyserver.ai.config.AiProperties;
import com.cocky.cockyserver.ai.dto.Difficulty;
import com.cocky.cockyserver.ai.dto.ExampleIo;
import com.cocky.cockyserver.ai.dto.ExecRequest;
import com.cocky.cockyserver.ai.dto.ExecResult;
import com.cocky.cockyserver.ai.dto.GeneratedProblem;
import com.cocky.cockyserver.ai.dto.GenerationItem;
import com.cocky.cockyserver.ai.dto.GenerationRequest;
import com.cocky.cockyserver.ai.dto.Language;
import com.cocky.cockyserver.ai.port.CodeExecutor;
import com.cocky.cockyserver.ai.prompt.PromptTemplates;
import com.cocky.cockyserver.ai.service.ProblemGeneratorService;
import com.cocky.cockyserver.ai.service.SimilarityChecker;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 숨김 테스트: 입력은 AI, 정답은 answerCode 실행 결과, 지문에는 예제 1번만. */
class HiddenTestGenerationTest {

    private static final String BODY = "두 수를 더하라.\n\n## 입력\na b\n\n## 출력\n합\n\n## 제한 조건\n작다";

    private final AiProperties props = new AiProperties(null, null, null, null, null, null);

    /** "a b" 입력의 합을 출력하는 가짜 정답 코드. FAIL/TIMEOUT/EMPTY 입력은 해당 상황을 흉내 낸다. */
    private static class FakeExecutor implements CodeExecutor {
        final List<String> ran = new ArrayList<>();

        @Override
        public ExecResult run(ExecRequest r) {
            ran.add(r.stdin());
            String in = r.stdin();
            if (in.startsWith("FAIL")) {
                return new ExecResult("", 1, false, null);
            }
            if (in.startsWith("TIMEOUT")) {
                return new ExecResult("", -1, true, null);
            }
            if (in.startsWith("EMPTY")) {
                return ExecResult.ok("  \n");
            }
            String[] p = in.strip().split("\\s+");
            return ExecResult.ok((Long.parseLong(p[0]) + Long.parseLong(p[1])) + "\n");
        }

        @Override
        public boolean available() {
            return true;
        }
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

    private static String json(List<Map<String, String>> examples, List<String> hidden) {
        return new ObjectMapper().valueToTree(Map.of("title", "합", "statement", BODY, "examples", examples,
                "hiddenInputs", hidden, "answerCode", "sum")).toString();
    }

    private static final List<Map<String, String>> EXAMPLES = List.of(
            Map.of("input", "1 2", "output", "3"), Map.of("input", "10 20", "output", "30"));

    private GenerationItem generate(FixedClient client, FakeExecutor executor) {
        var request = new GenerationRequest(List.of(Language.PYTHON), List.of(Difficulty.EASY),
                "구현", "시뮬레이션", List.of(), List.of());
        return new ProblemGeneratorService(client, executor, new SimilarityChecker(), props)
                .generate(request).items().get(0);
    }

    @Test
    void 같은_회차에_같은_제목이_있으면_제목_중복으로_재시도_끝에_실패한다() {
        FixedClient client = new FixedClient(props, json(EXAMPLES,
                List.of("0 0", "5 5", "100 200", "999999999 1", "7 8"))); // 제목은 항상 "합"
        var request = new GenerationRequest(List.of(Language.PYTHON), List.of(Difficulty.EASY),
                "구현", "시뮬레이션", List.of(), List.of()).withExistingTitles(List.of(" 합 "));

        GenerationItem item = new ProblemGeneratorService(client, new FakeExecutor(), new SimilarityChecker(), props)
                .generate(request).items().get(0);

        assertFalse(item.success());
        assertTrue(item.failReason().contains("같은 제목"), item.failReason());
    }

    @Test
    void 출력_첫_줄의_앞_공백은_보존한다() {
        // 별 피라미드처럼 첫 줄이 공백으로 시작하는 문제 — strip()이면 앞 공백이 사라져 정답이 오답 처리된다.
        CodeExecutor padded = new FakeExecutor() {
            @Override
            public ExecResult run(ExecRequest r) {
                String[] p = r.stdin().strip().split("\\s+");
                return ExecResult.ok("  " + (Long.parseLong(p[0]) + Long.parseLong(p[1])) + "\n");
            }
        };
        FixedClient client = new FixedClient(props, json(
                List.of(Map.of("input", "1 2", "output", "  3"), Map.of("input", "10 20", "output", "  30")),
                List.of("0 0", "5 5", "100 200", "7 8")));

        GenerationItem item = generate(client, (FakeExecutor) padded);

        assertTrue(item.success(), item.failReason());
        assertEquals("  3", item.problem().examples().get(0).output());
        assertEquals("  0", item.problem().hiddenTests().get(0).output());
    }

    @Test
    void 숨김_정답은_AI가_아니라_정답_코드_실행_결과로_확정된다() {
        FixedClient client = new FixedClient(props, json(EXAMPLES,
                List.of("0 0", "5 5", "100 200", "999999999 1", "7 8")));

        GenerationItem item = generate(client, new FakeExecutor());

        assertTrue(item.success(), item.failReason());
        List<ExampleIo> hidden = item.problem().hiddenTests();
        assertEquals(List.of("0", "10", "300", "1000000000", "15"),
                hidden.stream().map(ExampleIo::output).toList());
        assertEquals(List.of("0 0", "5 5", "100 200", "999999999 1", "7 8"),
                hidden.stream().map(ExampleIo::input).toList());
    }

    @Test
    void 지문에는_예제_1번만_있고_숨김_입력과_나머지_예제는_없다() {
        FixedClient client = new FixedClient(props, json(EXAMPLES,
                List.of("0 0", "5 5", "100 200", "999999999 1", "7 8")));

        String statement = generate(client, new FakeExecutor()).problem().statement();

        assertTrue(statement.contains("## 예제 입력 1\n1 2"));
        assertFalse(statement.contains("예제 입력 2"));
        assertFalse(statement.contains("10 20"));
        assertFalse(statement.contains("999999999"));
    }

    @Test
    void 실행_실패_타임아웃_빈_출력_입력은_버리고_3개_이상_남으면_성공한다() {
        FixedClient client = new FixedClient(props, json(EXAMPLES,
                List.of("FAIL 1", "TIMEOUT 1", "EMPTY 1", "5 5", "100 200", "7 8")));

        GenerationItem item = generate(client, new FakeExecutor());

        assertTrue(item.success(), item.failReason());
        assertEquals(List.of("5 5", "100 200", "7 8"),
                item.problem().hiddenTests().stream().map(ExampleIo::input).toList());
    }

    @Test
    void 유효한_숨김_입력이_3개_미만이면_재시도_끝에_실패한다() {
        FixedClient client = new FixedClient(props, json(EXAMPLES,
                List.of("FAIL 1", "TIMEOUT 1", "5 5", "100 200")));

        GenerationItem item = generate(client, new FakeExecutor());

        assertFalse(item.success());
        assertTrue(item.failReason().contains("숨김 테스트 부족"), item.failReason());
        assertEquals(props.generation().maxAttempts(), client.calls);
    }

    @Test
    void 예제와_겹치는_입력_중복_입력_2000자_초과_입력은_버린다() {
        String tooLong = "1 " + "0".repeat(2000);
        FixedClient client = new FixedClient(props, json(EXAMPLES,
                List.of("1 2", "10 20", "5 5", "5 5", tooLong, "3 4", "6 6")));
        FakeExecutor executor = new FakeExecutor();

        GenerationItem item = generate(client, executor);

        assertTrue(item.success(), item.failReason());
        assertEquals(List.of("5 5", "3 4", "6 6"),
                item.problem().hiddenTests().stream().map(ExampleIo::input).toList());
        assertFalse(executor.ran.contains(tooLong));
    }

    @Test
    void 숨김_입력이_하나도_없으면_실패한다() {
        FixedClient client = new FixedClient(props, json(EXAMPLES, List.of()));

        GenerationItem item = generate(client, new FakeExecutor());

        assertFalse(item.success());
    }

    @Test
    void 테스트케이스는_문제당_최대_8개이고_예제_1번만_sample_대상이다() {
        List<Map<String, String>> four = List.of(Map.of("input", "1 1", "output", "2"),
                Map.of("input", "2 2", "output", "4"), Map.of("input", "3 3", "output", "6"),
                Map.of("input", "4 4", "output", "8"));
        FixedClient client = new FixedClient(props, json(four,
                List.of("5 5", "6 6", "7 7", "8 8", "9 9", "10 10", "11 11")));

        GeneratedProblem p = generate(client, new FakeExecutor()).problem();

        assertEquals(3, p.examples().size());
        assertEquals(5, p.hiddenTests().size());
        assertEquals(8, p.allTestCases().size());
        assertEquals("1 1", p.allTestCases().get(0).input());
    }

    @Test
    void 생성_프롬프트는_숨김_입력_5개와_출력_금지를_요구한다() {
        assertTrue(PromptTemplates.GENERATION_SYSTEM.contains("hiddenInputs"));
        assertTrue(PromptTemplates.GENERATION_SYSTEM.contains("정확히 5개"));
        assertTrue(PromptTemplates.GENERATION_SYSTEM.contains("출력은 쓰지 않는다"));
        assertTrue(PromptTemplates.GENERATION_SYSTEM.contains("2000자 이하"));
    }
}
