package com.cocky.cockyserver.ai.client;

import com.cocky.cockyserver.ai.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * OpenAI Chat Completions 얇은 래퍼(RestClient, 무의존).
 *
 * <p>시크릿(api-key)은 Authorization 헤더로만 전달하며 로그·프롬프트에 절대 싣지 않는다.
 */
public class OpenAiClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiClient.class);

    /** system 메시지 끝에 붙이는 JSON-only 지시. json-mode=false(response_format 미전송)일 때 chatJson에서만 쓴다. */
    static final String JSON_ONLY_INSTRUCTION = "반드시 JSON 객체 하나만 출력하고 코드블록이나 설명은 붙이지 말 것";

    /**
     * 기본 최대 출력 토큰(문제 생성·기간 총평·닉네임이 쓰는 공유 클라이언트). 추론 모델은 추론 토큰도 여기에
     * 포함되므로 넉넉히 둔다. 즉시 피드백처럼 짧은 응답만 받는 용도는 생성자로 더 작은 값을 준다.
     */
    static final int DEFAULT_MAX_COMPLETION_TOKENS = 16000;
    /** 연결 제한 시간. 읽기(응답 대기) 제한과 따로 짧게 둬서 서버가 안 열릴 때 오래 기다리지 않게 한다. */
    static final long CONNECT_TIMEOUT_MS = 5000;

    private final RestClient restClient;
    private final boolean jsonMode;
    private final long timeoutMs;
    private final int maxCompletionTokens;

    /**
     * classic Jackson2 {@code ObjectMapper}({@link com.cocky.cockyserver.global.config.JacksonConfig})를
     * 받아 {@link MappingJackson2HttpMessageConverter}로 명시 등록한다. Boot 4.1 기본 컨버터 체인은
     * Jackson 3 기반이라 classic {@link JsonNode} 응답을 파싱하지 못한다
     * ({@code InvalidDefinitionException: Type definition error} 발생) — {@code DataGsmOauthClient}와
     * 동일한 패턴.
     *
     * <p>타임아웃은 {@code props.openai().timeoutMs()}(생성용 기본값)를 쓴다. 호출 목적별로 다른
     * 타임아웃이 필요하면(예: 즉시 피드백) {@link #OpenAiClient(AiProperties, ObjectMapper, long)}를 쓴다.
     */
    public OpenAiClient(AiProperties props, ObjectMapper objectMapper) {
        this(props, objectMapper, props.openai().timeoutMs());
    }

    /**
     * 호출 목적별로 connect/read 타임아웃을 달리 쓰고 싶을 때의 생성자(단계 1: 즉시 피드백 전용
     * 타임아웃 분리). {@link SimpleClientHttpRequestFactory}는 인스턴스마다 타임아웃이 고정이라
     * 요청 단위로 바꿀 수 없으므로, 목적별로 별도 {@code OpenAiClient} 인스턴스를 만드는 방식을
     * 택했다 — baseUrl/apiKey는 여전히 {@code props.openai()}를 그대로 쓰고 timeoutMs만 override한다.
     */
    public OpenAiClient(AiProperties props, ObjectMapper objectMapper, long timeoutMs) {
        this(props, objectMapper, timeoutMs, DEFAULT_MAX_COMPLETION_TOKENS);
    }

    /** 타임아웃과 최대 출력 토큰({@code max_completion_tokens})을 용도별로 정하는 생성자. */
    public OpenAiClient(AiProperties props, ObjectMapper objectMapper, long timeoutMs, int maxCompletionTokens) {
        AiProperties.OpenAi cfg = props.openai();
        this.maxCompletionTokens = maxCompletionTokens;
        this.jsonMode = cfg.jsonMode();
        this.timeoutMs = timeoutMs;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.min(timeoutMs, CONNECT_TIMEOUT_MS)));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter(objectMapper);
        this.restClient = RestClient.builder()
                .baseUrl(cfg.baseUrl())
                .defaultHeader("Authorization", "Bearer " + cfg.apiKey())
                .requestFactory(factory)
                .messageConverters(converters -> {
                    converters.clear();
                    converters.add(converter);
                })
                .build();
    }

    /**
     * 재시도해도 소용없는 오류인지 판별한다.
     * 401·403(키 오류·권한 없음)과 429 중 insufficient_quota/credit_balance_exhausted(크레딧 소진)만
     * 재시도 불가. 400은 재시도 가능으로 둔다 — 문제 생성이 재시도 불가 오류를 만나면 남은 조합 전체를
     * 건너뛰므로, 요청 하나가 400을 받았다고 그날 회차 전체가 실패하지 않게 한다.
     * 일반 429(rate limit)·5xx·타임아웃은 재시도 가능.
     */
    static boolean isRetryable(RestClientException e) {
        if (e instanceof RestClientResponseException re) {
            int status = re.getStatusCode().value();
            if (status == 401 || status == 403) {
                return false;
            }
            if (status == 429) {
                String body = re.getResponseBodyAsString();
                return !(body.contains("insufficient_quota") || body.contains("credit_balance_exhausted"));
            }
        }
        return true;
    }

    /** 예외 체인의 가장 안쪽 원인. 순환 참조 방어를 위해 깊이를 제한한다. */
    public static Throwable rootCause(Throwable t) {
        Throwable cur = t;
        for (int i = 0; i < 20 && cur.getCause() != null && cur.getCause() != cur; i++) {
            cur = cur.getCause();
        }
        return cur;
    }

    /**
     * JSON 객체 응답 강제(문제 생성 등 구조화 출력용). content(JSON 문자열) 반환.
     * json-mode=true면 response_format(json_object)을 보내고, false면 보내지 않고 system 메시지 끝에
     * JSON-only 지시를 붙인다. 어느 쪽이든 응답의 코드블록·앞뒤 설명은 {@link #extractJsonObject}로 걷어낸다.
     */
    public String chatJson(String model, String systemPrompt, String userPrompt) {
        String system = jsonMode ? systemPrompt : systemPrompt + "\n" + JSON_ONLY_INSTRUCTION;
        return extractJsonObject(chat(model, system, userPrompt, jsonMode));
    }

    /**
     * ```json ... ``` 코드블록 감싸기나 앞뒤 설명이 붙은 응답에서 첫 '{'부터 마지막 '}'까지만 잘라낸다.
     * 중괄호가 없거나 순서가 맞지 않으면 원문을 그대로 돌려줘 호출부의 파싱 실패 처리에 맡긴다.
     */
    static String extractJsonObject(String raw) {
        if (raw == null) {
            return null;
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return raw;
        }
        return raw.substring(start, end + 1);
    }

    /** 자유 텍스트 응답(총평·닉네임 등). */
    public String chatText(String model, String systemPrompt, String userPrompt) {
        return chat(model, systemPrompt, userPrompt, false);
    }

    private String chat(String model, String systemPrompt, String userPrompt, boolean sendResponseFormat) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("model", model);
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        body.put("max_completion_tokens", maxCompletionTokens);
        if (sendResponseFormat) {
            body.put("response_format", Map.of("type", "json_object"));
        }

        JsonNode response;
        long startNanos = System.nanoTime();
        try {
            response = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException e) {
            // 401/429/5xx/타임아웃 등 — 호출부(오케스트레이터)가 OpenAiException.isRetryable()로 재시도 판단.
            boolean retryable = isRetryable(e);
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
            Throwable root = rootCause(e);
            // 요청 본문·API 키는 찍지 않는다. root cause는 클래스+메시지만(타임아웃 vs 연결 끊김 vs 5xx 구분용).
            log.warn("OpenAI 호출 실패(model={}, retryable={}, elapsedMs={}, timeoutMs={}, rootCause={}: {}): {}",
                    model, retryable, elapsedMs, timeoutMs,
                    root.getClass().getName(), root.getMessage(), e.getMessage());
            throw new OpenAiException("OpenAI 호출 실패: " + e.getMessage(), e, retryable);
        }

        if (response == null || !response.has("choices") || response.get("choices").isEmpty()) {
            log.warn("OpenAI 응답에 choices 없음");
            throw new OpenAiException("OpenAI 응답 형식 오류");
        }
        JsonNode choice = response.get("choices").get(0);
        // finish_reason이 없는 호환 엔드포인트는 통과시키고, stop이 아니면(length 등) 잘리거나 막힌 응답이다.
        String finishReason = choice.path("finish_reason").asText("");
        if (!finishReason.isEmpty() && !"stop".equals(finishReason)) {
            log.warn("OpenAI 응답이 정상 종료되지 않음(model={}, finish_reason={})", model, finishReason);
            throw new OpenAiException("OpenAI 응답이 정상 종료되지 않음(finish_reason=" + finishReason
                    + ("length".equals(finishReason) ? ": 응답이 길이 제한으로 잘림" : "") + ")");
        }
        return choice.path("message").path("content").asText();
    }
}
