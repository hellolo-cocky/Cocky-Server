package com.cocky.cockyserver.ai.service;

import com.cocky.cockyserver.ai.client.OpenAiClient;
import com.cocky.cockyserver.ai.client.OpenAiException;
import com.cocky.cockyserver.ai.config.AiProperties;
import com.cocky.cockyserver.ai.dto.FeedbackCategory;
import com.cocky.cockyserver.ai.dto.TranslatedProblem;
import com.cocky.cockyserver.ai.port.TranslationFailedException;
import com.cocky.cockyserver.ai.port.Translator;
import com.cocky.cockyserver.ai.prompt.PromptTemplates;
import com.cocky.cockyserver.ai.prompt.StatementFormat;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 문제·피드백 일본어 번역. 모델 출력을 그대로 믿지 않고, 숫자·변수명·출력 문구·섹션 제목이 원문과 같은지
 * 확인한 번역만 내보낸다. 지문의 조건이 바뀌면 지문대로 풀어도 틀리기 때문이다.
 */
public class TranslationService implements Translator {

    private static final Logger log = LoggerFactory.getLogger(TranslationService.class);

    private static final int MAX_TITLE_LENGTH = 200;
    private static final Pattern HANGUL = Pattern.compile("[가-힣]");
    private static final Pattern KANA = Pattern.compile("[ぁ-んァ-ヶ]");
    private static final Pattern QUOTED = Pattern.compile("[\"'`“”‘’「]([^\"'`“”‘’「」\\n]{1,40})[\"'`“”‘’」]");
    private static final Pattern ASCII_WORD = Pattern.compile("[A-Za-z0-9_]+");

    private final OpenAiClient problemClient;
    private final OpenAiClient feedbackClient;
    private final AiProperties props;
    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /** feedbackClient는 사용자가 화면에서 기다리는 경로라 짧은 타임아웃을 쓴다. */
    public TranslationService(OpenAiClient problemClient, OpenAiClient feedbackClient, AiProperties props) {
        this.problemClient = problemClient;
        this.feedbackClient = feedbackClient;
        this.props = props;
    }

    @Override
    public TranslatedProblem translateProblem(String title, String statement) {
        StatementFormat.Split split = StatementFormat.splitExamples(statement);
        Set<String> keep = koreanTerms(split.body(), split.examples());
        int maxAttempts = props.generation().maxAttempts();
        RuntimeException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                TranslatedProblem translated = read(problemClient.chatJson(props.models().generation(),
                        PromptTemplates.TRANSLATE_PROBLEM_SYSTEM,
                        PromptTemplates.translateProblemUser(title, split.body(), keep,
                                last == null ? null : last.getMessage())), TranslatedProblem.class);
                requireFaithful(split.body(), translated, keep);
                return new TranslatedProblem(translated.title().strip(),
                        translated.statement().strip() + split.examples());
            } catch (RuntimeException e) {
                last = e;
                log.warn("문제 번역 시도 {}/{} 실패: {}", attempt, maxAttempts, e.getMessage());
                if (!isRetryable(e)) {
                    break;
                }
            }
        }
        throw failure("문제 번역 실패", last);
    }

    /** 사용자가 기다리는 경로라 한 번만 시도한다. 실패하면 호출부가 한국어를 보여주고 다음에 다시 시도한다. */
    @Override
    public String translateFeedback(String comment) {
        try {
            String translated = InstantFeedbackService.stripCode(read(
                    feedbackClient.chatJson(props.models().generation(),
                            PromptTemplates.TRANSLATE_FEEDBACK_SYSTEM,
                            PromptTemplates.translateFeedbackUser(comment)), TranslatedComment.class).comment());
            if (!KANA.matcher(translated).find()) {
                throw new IllegalStateException("일본어가 아님");
            }
            if (!categoryLabels(comment).equals(categoryLabels(translated))) {
                throw new IllegalStateException("항목명 표시가 원문과 다름");
            }
            return translated;
        } catch (RuntimeException e) {
            throw failure("피드백 번역 실패", e);
        }
    }

    private record TranslatedComment(String comment) {
    }

    private <T> T read(String json, Class<T> type) {
        try {
            T value = mapper.readValue(json, type);
            if (value == null) {
                throw new IllegalStateException("번역 응답이 비어 있음");
            }
            return value;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("번역 JSON 파싱 실패: " + e.getOriginalMessage(), e);
        }
    }

    private static void requireFaithful(String body, TranslatedProblem translated, Set<String> keep) {
        String title = translated.title();
        String statement = translated.statement();
        if (title == null || title.isBlank() || title.strip().length() > MAX_TITLE_LENGTH) {
            throw new IllegalStateException("제목이 비었거나 " + MAX_TITLE_LENGTH + "자를 넘음");
        }
        if (statement == null || !KANA.matcher(statement).find()) {
            throw new IllegalStateException("지문이 일본어가 아님");
        }
        if (!StatementFormat.missingSections(statement).equals(StatementFormat.missingSections(body))) {
            throw new IllegalStateException("섹션 제목(## 입력, ## 출력, ## 제한 조건)이 원문과 다름");
        }
        if (!StatementFormat.splitExamples(statement).examples().isEmpty()) {
            throw new IllegalStateException("지문에 예제를 추가함");
        }
        Set<String> lost = asciiWords(body);
        lost.removeAll(asciiWords(statement));
        keep.stream().filter(term -> !statement.contains(term)).forEach(lost::add);
        if (!lost.isEmpty()) {
            throw new IllegalStateException("원문의 숫자·변수명·출력 문구가 빠짐: " + lost);
        }
    }

    private static Set<String> asciiWords(String text) {
        return ASCII_WORD.matcher(text).results().map(r -> r.group()).collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * 프로그램이 출력할 한국어 문구: 지문에서 따옴표로 감싼 것과, 예제 값 중 지문에도 있는 것.
     * 숨김 테스트는 AI에 보내지 않으므로 공개된 지문과 예제에서만 찾는다.
     */
    static Set<String> koreanTerms(String body, String examples) {
        Set<String> terms = new LinkedHashSet<>();
        QUOTED.matcher(body).results().map(r -> r.group(1)).filter(term -> HANGUL.matcher(term).find())
                .forEach(terms::add);
        examples.lines().map(String::strip).filter(line -> !line.startsWith("#")).forEach(line -> {
            if (appearsIn(body, line)) {
                terms.add(line);
                return;
            }
            for (String word : line.split("\\s+")) {
                if (appearsIn(body, word)) {
                    terms.add(word);
                }
            }
        });
        return terms;
    }

    private static boolean appearsIn(String body, String term) {
        if (!HANGUL.matcher(term).find()) {
            return false;
        }
        // 한 글자는 조사("가")나 단어 일부와 겹치므로 따로 떨어져 있을 때만 출력 문구로 본다.
        return term.length() > 1 ? body.contains(term)
                : Pattern.compile("(?<![가-힣])" + Pattern.quote(term) + "(?![가-힣])").matcher(body).find();
    }

    /** 줄 맨 앞에 "항목명:"으로 나온 항목들. */
    private static List<FeedbackCategory> categoryLabels(String comment) {
        List<String> lines = comment.lines().map(String::strip).toList();
        return List.of(FeedbackCategory.values()).stream()
                .filter(category -> lines.stream().anyMatch(line -> line.startsWith(category.label() + ":")))
                .toList();
    }

    private static boolean isRetryable(RuntimeException e) {
        return !(e instanceof OpenAiException oe) || oe.isRetryable();
    }

    private static TranslationFailedException failure(String what, RuntimeException cause) {
        return new TranslationFailedException(what + ": " + (cause == null ? "시도 횟수 0" : cause.getMessage()),
                cause, cause == null || isRetryable(cause));
    }
}
