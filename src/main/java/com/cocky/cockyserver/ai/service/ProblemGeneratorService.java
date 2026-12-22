package com.cocky.cockyserver.ai.service;

import com.cocky.cockyserver.ai.client.OpenAiClient;
import com.cocky.cockyserver.ai.client.OpenAiException;
import com.cocky.cockyserver.ai.config.AiProperties;
import com.cocky.cockyserver.ai.dto.Difficulty;
import com.cocky.cockyserver.ai.dto.ExampleIo;
import com.cocky.cockyserver.ai.dto.ExecRequest;
import com.cocky.cockyserver.ai.dto.ExecResult;
import com.cocky.cockyserver.ai.dto.GeneratedProblem;
import com.cocky.cockyserver.ai.dto.GenerationItem;
import com.cocky.cockyserver.ai.dto.GenerationOutcome;
import com.cocky.cockyserver.ai.dto.GenerationRequest;
import com.cocky.cockyserver.ai.dto.Language;
import com.cocky.cockyserver.ai.exec.DemoExecutor;
import com.cocky.cockyserver.ai.port.CodeExecutor;
import com.cocky.cockyserver.ai.port.ProblemGenerator;
import com.cocky.cockyserver.ai.prompt.PromptTemplates;
import com.cocky.cockyserver.ai.prompt.StatementFormat;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 문제 생성 오케스트레이션: 생성 → 중복검사 → 정답검증 → 난이도확인, 조합당 재시도.
 */
public class ProblemGeneratorService implements ProblemGenerator {

    private static final Logger log = LoggerFactory.getLogger(ProblemGeneratorService.class);

    /** 숨김 테스트: 입력 하나의 최대 길이, 유지해야 하는 최소/최대 개수. 예제 최대 3 + 숨김 최대 5 = 문제당 8개. */
    private static final int MAX_HIDDEN_INPUT_LENGTH = 2000;
    private static final int MIN_HIDDEN_TESTS = 3;
    private static final int MAX_HIDDEN_TESTS = 5;
    private static final int MAX_EXAMPLES = 3;

    private final OpenAiClient openAi;
    private final CodeExecutor executor;
    private final SimilarityChecker similarity;
    private final AiProperties props;
    private final ObjectMapper mapper = new ObjectMapper();

    public ProblemGeneratorService(OpenAiClient openAi, CodeExecutor executor,
                                   SimilarityChecker similarity, AiProperties props) {
        this.openAi = openAi;
        this.executor = executor;
        this.similarity = similarity;
        this.props = props;
    }

    @Override
    public GenerationOutcome generate(GenerationRequest request) {
        List<GenerationItem> items = new ArrayList<>();
        List<String> seenStatements = new ArrayList<>(request.pastStatements());
        List<String> seenTitles = new ArrayList<>(request.existingTitles());
        String abortReason = null; // 재시도 불가 오류(크레딧 소진·키 오류)가 나면 이후 조합은 시도하지 않는다.
        for (Language lang : request.languages()) {
            for (Difficulty diff : request.difficulties()) {
                if (abortReason != null) {
                    // 같은 키로는 어차피 전부 실패 — 호출 없이 실패 레코드만 채워 조합 수(로그 행 수)를 맞춘다.
                    items.add(GenerationItem.failure(lang, diff, 0, "재시도 불가 오류로 건너뜀: " + abortReason));
                    continue;
                }
                try {
                    GenerationItem item = generateOne(request, lang, diff, seenStatements, seenTitles);
                    items.add(item);
                    if (item.success()) {
                        seenStatements.add(item.problem().statement());
                        seenTitles.add(item.problem().title());
                    }
                } catch (FatalOpenAiException e) {
                    log.error("[{}/{}] 재시도 불가 OpenAI 오류 — 남은 조합 생성을 중단한다: {}",
                            lang, diff, e.getMessage());
                    abortReason = e.getMessage();
                    items.add(e.item);
                }
            }
        }
        return new GenerationOutcome(items);
    }

    /** 재시도 불가 오류로 생성 전체를 중단해야 할 때 generateOne → generate로 올리는 내부 신호. */
    private static class FatalOpenAiException extends RuntimeException {
        private final transient GenerationItem item;

        FatalOpenAiException(String message, GenerationItem item) {
            super(message);
            this.item = item;
        }
    }

    /**
     * 조합 하나 생성. 재시도 소진 시 예외 대신 실패 레코드 반환
     * — 다른 조합의 성공분을 보존한다(백엔드 ai_generation_log 부분 저장 대응).
     */
    private GenerationItem generateOne(GenerationRequest req, Language lang, Difficulty diff,
                                       List<String> seenStatements, List<String> seenTitles) {
        int maxAttempts = props.generation().maxAttempts();
        String lastReason = "알 수 없음";
        Parsed lastFailed = null;
        // maxAttempts는 재시도 횟수가 아니라 총 시도 횟수다 (1이면 단발 호출)
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                // 재시도면 직전 실패 사유를 프롬프트에 붙여 같은 실수 재생산을 막는다.
                String feedback = attempt == 1 ? null : lastReason;
                String json = openAi.chatJson(props.models().generation(),
                        PromptTemplates.GENERATION_SYSTEM,
                        PromptTemplates.generationUser(req, lang, diff, feedback, seenTitles));
                Parsed parsed = parse(json);

                final String newTitle = parsed.title;
                if (seenTitles.stream().anyMatch(t -> sameTitle(t, newTitle))) {
                    lastReason = "같은 회차에 같은 제목이 이미 있음: " + parsed.title;
                    lastFailed = parsed;
                    log.info("[{}/{}] 재생성 — {} (시도 {})", lang, diff, lastReason, attempt);
                    continue;
                }

                if (similarity.isDuplicate(parsed.statement, seenStatements,
                        props.generation().similarityThreshold())) {
                    lastReason = "기존 문제와 유사도 초과";
                    lastFailed = parsed;
                    log.info("[{}/{}] 재생성 — {} (시도 {})", lang, diff, lastReason, attempt);
                    continue;
                }

                VerifyOutcome verified = verifyExamples(lang, parsed);
                if (!verified.ok()) {
                    // 백지 재생성 전에 1회 수리: 지문·예제 고정, answerCode만 교정.
                    Parsed repaired = tryRepair(lang, parsed, verified.reason());
                    VerifyOutcome reverified = repaired == null ? null : verifyExamples(lang, repaired);
                    if (reverified == null || !reverified.ok()) {
                        lastReason = reverified != null ? reverified.reason() : verified.reason();
                        lastFailed = parsed;
                        log.info("[{}/{}] 재생성 — 수리 불발, {} (시도 {})", lang, diff, lastReason, attempt);
                        continue;
                    }
                    log.info("[{}/{}] 정답 코드 수리로 통과 (시도 {})", lang, diff, attempt);
                    parsed = repaired;
                    verified = reverified;
                }

                // 유사도·난이도 확인은 예제를 붙이기 전 지문으로 끝났다. 저장용 지문에만 검증된 예제를 붙인다.
                // 숨김 테스트: 입력만 AI 것을 쓰고 정답은 검증된 answerCode 실행 결과로 확정한다.
                // 3개 미만이면 예외 → 아래 catch에서 사유를 남기고 재시도한다.
                List<ExampleIo> hiddenTests = confirmHiddenTests(lang, parsed, verified.examples());
                // 지문에는 예제 1번만 공개한다. 나머지 예제와 숨김 테스트는 채점에만 쓴다.
                String statementWithExamples = StatementFormat.withExamples(parsed.statement,
                        verified.examples().subList(0, 1));
                GeneratedProblem problem = new GeneratedProblem(lang, diff, parsed.title,
                        statementWithExamples, verified.examples(), hiddenTests, parsed.answerCode,
                        req.roundSubtype());
                return GenerationItem.success(problem, attempt);
            } catch (RuntimeException e) {
                if (e instanceof OpenAiException oe && !oe.isRetryable()) {
                    // 크레딧 소진·키 오류 — 남은 시도 횟수가 있어도 즉시 포기.
                    log.error("[{}/{}] 재시도 불가 오류 — 시도 {}에서 포기: {}", lang, diff, attempt, e.getMessage());
                    throw new FatalOpenAiException(e.getMessage(),
                            GenerationItem.failure(lang, diff, attempt, e.getMessage()));
                }
                lastReason = e.getMessage();
                log.warn("[{}/{}] 생성 시도 {} 실패: {}", lang, diff, attempt, e.getMessage());
            }
        }
        log.error("[{}/{}] 총 {}회 시도 소진 — 실패 조합으로 보고(성공분 보존): {}",
                lang, diff, maxAttempts, lastReason);
        if (lastFailed != null) {
            // 사후 분석용 — 실패 문제의 지문이 없으면 불일치 원인 역추정이 안 된다.
            log.error("[{}/{}] 마지막 실패 문제: 제목=[{}] 지문=[{}]",
                    lang, diff, lastFailed.title, abbreviate(lastFailed.statement, 400));
        }
        return GenerationItem.failure(lang, diff, maxAttempts, lastReason);
    }

    /** 각 예제 input으로 정답 코드를 실행해 declared output과 일치하면 실행 출력으로 확정. */
    private VerifyOutcome verifyExamples(Language lang, Parsed parsed) {
        if (executor instanceof DemoExecutor) {
            // 로컬 툴체인 부재 등 — 실행 검증 생략(선언된 예제 신뢰). 운영에서 local 실행기 권장.
            log.warn("데모 실행기 사용 중 — 정답 실행 검증을 생략한다");
            return VerifyOutcome.ok(parsed.examples);
        }
        List<ExampleIo> confirmed = new ArrayList<>();
        for (ExampleIo ex : parsed.examples) {
            ExecResult r = executor.run(new ExecRequest(lang, parsed.answerCode, ex.input()));
            if (!r.success()) {
                String detail = r.timedOut() ? "타임아웃"
                        : r.compileError() != null ? abbreviate(r.compileError())
                        : "비정상 종료(exit=" + r.exitCode() + ")";
                return VerifyOutcome.fail("정답 코드 실행 실패 — " + detail);
            }
            String expected = normalize(ex.output());
            String actual = normalize(r.stdout());
            if (!expected.equals(actual)) {
                // 비교에 쓴 정규화 값을 그대로 찍는다 — 공백/개행 차이도 escape로 가시화.
                return VerifyOutcome.fail("정답 코드 출력 불일치 — 기대=[%s] 실제=[%s]"
                        .formatted(visible(expected), visible(actual)));
            }
            confirmed.add(new ExampleIo(ex.input(), r.stdout().stripTrailing()));
        }
        if (confirmed.isEmpty()) {
            return VerifyOutcome.fail("검증할 예제가 없음");
        }
        return VerifyOutcome.ok(confirmed);
    }

    /**
     * 숨김 입력을 정답 코드로 실행해 (입력, 출력) 쌍으로 확정한다. 입력이 비었거나 2000자 초과이거나 예제·다른
     * 숨김 입력과 겹치면, 실행이 실패·타임아웃이거나 출력이 비면 그 입력을 버린다. 남은 게 {@link #MIN_HIDDEN_TESTS}개
     * 미만이면 예외(재시도). 예제와 합쳐 {@link GeneratedProblem#MAX_TEST_CASES}개를 넘지 않게 자른다.
     */
    private List<ExampleIo> confirmHiddenTests(Language lang, Parsed parsed, List<ExampleIo> examples) {
        if (executor instanceof DemoExecutor) {
            log.warn("데모 실행기 사용 중 — 숨김 테스트 생성을 생략한다");
            return List.of();
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        examples.forEach(ex -> seen.add(normalize(ex.input())));
        int limit = Math.min(MAX_HIDDEN_TESTS, GeneratedProblem.MAX_TEST_CASES - examples.size());
        List<ExampleIo> confirmed = new ArrayList<>();
        for (String input : parsed.hiddenInputs) {
            if (confirmed.size() >= limit) {
                break;
            }
            if (input == null || input.isBlank() || input.length() > MAX_HIDDEN_INPUT_LENGTH
                    || !seen.add(normalize(input))) {
                continue;
            }
            ExecResult r = executor.run(new ExecRequest(lang, parsed.answerCode, input));
            if (!r.success() || r.stdout() == null || r.stdout().isBlank()) {
                log.info("숨김 입력 폐기 — 실행 실패/타임아웃/빈 출력(timedOut={})", r.timedOut());
                continue;
            }
            confirmed.add(new ExampleIo(input, r.stdout().stripTrailing()));
        }
        if (confirmed.size() < MIN_HIDDEN_TESTS) {
            throw new IllegalStateException("숨김 테스트 부족 — 유효한 입력 %d개(최소 %d개 필요)"
                    .formatted(confirmed.size(), MIN_HIDDEN_TESTS));
        }
        return confirmed;
    }

    /** 예제 검증 결과. reason이 null이면 성공, 아니면 실패 사유(원인별 구분). */
    private record VerifyOutcome(List<ExampleIo> examples, String reason) {
        boolean ok() {
            return reason == null;
        }

        static VerifyOutcome ok(List<ExampleIo> examples) {
            return new VerifyOutcome(examples, null);
        }

        static VerifyOutcome fail(String reason) {
            return new VerifyOutcome(null, reason);
        }
    }

    /** 출력 불일치 로그용: 제어문자를 escape로 가시화하고 120자 제한. 원문 공백 보존. */
    private static String visible(String s) {
        String escaped = s.replace("\\", "\\\\").replace("\n", "\\n")
                .replace("\r", "\\r").replace("\t", "\\t");
        return escaped.length() <= 120 ? escaped : escaped.substring(0, 117) + "...";
    }

    /**
     * 검증 실패한 answerCode를 지문·예제 고정 상태로 1회 수리 시도.
     * 실패(호출 오류·빈 코드)면 null — 호출부가 백지 재생성으로 폴백한다.
     */
    private Parsed tryRepair(Language lang, Parsed parsed, String failReason) {
        try {
            String json = openAi.chatJson(props.models().generation(),
                    PromptTemplates.REPAIR_SYSTEM,
                    PromptTemplates.repairUser(lang, parsed.statement, parsed.examples,
                            parsed.answerCode, failReason));
            String code = mapper.readTree(json).path("answerCode").asText("");
            if (code.isBlank()) {
                return null;
            }
            return new Parsed(parsed.title, parsed.statement, code, parsed.examples, parsed.hiddenInputs);
        } catch (com.fasterxml.jackson.core.JsonProcessingException | RuntimeException e) {
            log.debug("정답 코드 수리 호출 실패: {}", e.getMessage());
            return null;
        }
    }

    /** 컴파일/실행 오류 로그용 축약: 개행 제거 후 120자 제한. */
    private static String abbreviate(String s) {
        return abbreviate(s, 120);
    }

    private static String abbreviate(String s, int max) {
        if (s == null) {
            return "";
        }
        String oneLine = s.strip().replaceAll("\\s*\\R\\s*", " ⏎ ");
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max - 3) + "...";
    }

    /** 공백·대소문자를 무시한 제목 일치. */
    private static boolean sameTitle(String a, String b) {
        return normalizeTitle(a).equals(normalizeTitle(b));
    }

    private static String normalizeTitle(String t) {
        return t == null ? "" : t.replaceAll("\\s+", "").toLowerCase();
    }

    private Parsed parse(String json) {
        try {
            JsonNode root = mapper.readTree(json);
            String title = root.path("title").asText("");
            // AI가 그래도 쓴 예제 섹션은 제거한다 — 예제는 검증 통과 후 서버가 직접 붙인다(StatementFormat).
            String statement = StatementFormat.stripExampleSections(root.path("statement").asText(""));
            String answerCode = root.path("answerCode").asText("");
            if (statement.isBlank() || answerCode.isBlank()) {
                throw new IllegalStateException("생성 JSON 필수 필드 누락");
            }
            if (title.isBlank() || title.length() > 200) {
                throw new IllegalStateException("문제 제목이 비었거나 200자를 넘음");
            }
            List<String> missingSections = StatementFormat.missingSections(statement);
            if (!missingSections.isEmpty()) {
                // 재시도 시 직전 실패 사유로 프롬프트에 붙어 모델이 제목을 채워 다시 생성한다.
                throw new IllegalStateException("지문 형식 누락 — 필수 제목 없음: " + missingSections);
            }
            List<ExampleIo> examples = new ArrayList<>();
            for (JsonNode ex : root.path("examples")) {
                examples.add(new ExampleIo(ex.path("input").asText(""), ex.path("output").asText("")));
            }
            if (examples.isEmpty()) {
                throw new IllegalStateException("예제가 없음");
            }
            // 예제는 최대 3개까지만 쓴다(예제 + 숨김 5개 = 문제당 최대 8개 테스트).
            if (examples.size() > MAX_EXAMPLES) {
                examples = new ArrayList<>(examples.subList(0, MAX_EXAMPLES));
            }
            List<String> hiddenInputs = new ArrayList<>();
            for (JsonNode node : root.path("hiddenInputs")) {
                hiddenInputs.add(node.asText(""));
            }
            return new Parsed(title, statement, answerCode, examples, hiddenInputs);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("생성 JSON 파싱 실패: " + e.getMessage(), e);
        }
    }

    private String normalize(String s) {
        return s == null ? "" : s.strip().replace("\r\n", "\n");
    }

    private record Parsed(String title, String statement, String answerCode, List<ExampleIo> examples,
                          List<String> hiddenInputs) {
    }
}
