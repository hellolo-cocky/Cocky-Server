package com.cocky.cockyserver.ai.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cocky.cockyserver.ai.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * chatJson의 json-mode(response_format 전송 여부)와 응답 JSON 추출을 실제 HTTP 왕복으로 검증한다.
 * 가짜 서버가 받은 요청 body를 캡처해 response_format 유무와 system 메시지를 확인한다.
 */
class OpenAiClientJsonModeTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private HttpServer server;
    private final AtomicReference<JsonNode> lastRequest = new AtomicReference<>();
    private volatile String replyContent = "{\"ok\":true}";
    private volatile String finishReason = "stop";

    @BeforeEach
    void startFakeServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", exchange -> {
            lastRequest.set(MAPPER.readTree(exchange.getRequestBody().readAllBytes()));
            byte[] bytes = MAPPER.writeValueAsString(
                    Map.of("choices", java.util.List.of(Map.of(
                            "finish_reason", finishReason, "message", Map.of("content", replyContent)))))
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopFakeServer() {
        server.stop(0);
    }

    private OpenAiClient client(Boolean jsonMode) {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        AiProperties props = new AiProperties(
                new AiProperties.OpenAi("test-key", baseUrl, 5000, jsonMode), null, null, null, null, null);
        return new OpenAiClient(props, MAPPER);
    }

    private String systemContent() {
        return lastRequest.get().path("messages").get(0).path("content").asText();
    }

    // ── response_format / system 지시 ──────────────────────────────────────────

    @Test
    void json_mode_기본값은_true라_response_format_json_object를_보낸다() {
        client(null).chatJson("m", "시스템", "유저");

        assertEquals("json_object", lastRequest.get().path("response_format").path("type").asText());
        assertEquals("시스템", systemContent());   // 지시를 덧붙이지 않는다
    }

    @Test
    void json_mode_false면_response_format을_보내지_않고_system_끝에_JSON_지시를_붙인다() {
        client(false).chatJson("m", "시스템", "유저");

        assertFalse(lastRequest.get().has("response_format"));
        assertEquals("시스템\n" + OpenAiClient.JSON_ONLY_INSTRUCTION, systemContent());
        assertEquals("반드시 JSON 객체 하나만 출력하고 코드블록이나 설명은 붙이지 말 것",
                OpenAiClient.JSON_ONLY_INSTRUCTION);
    }

    @Test
    void json_mode_false여도_chatText는_system을_그대로_보낸다() {
        client(false).chatText("m", "시스템", "유저");

        assertFalse(lastRequest.get().has("response_format"));
        assertEquals("시스템", systemContent());
    }

    @Test
    void 샘플링_파라미터는_어느_모드에서도_보내지_않는다() {
        client(false).chatJson("m", "시스템", "유저");

        for (String key : new String[] {"temperature", "top_p", "n", "seed"}) {
            assertFalse(lastRequest.get().has(key), key);
        }
    }

    @Test
    void max_completion_tokens를_보내고_생성자로_용도별_값을_줄_수_있다() {
        client(null).chatJson("m", "시스템", "유저");
        assertEquals(OpenAiClient.DEFAULT_MAX_COMPLETION_TOKENS, lastRequest.get().path("max_completion_tokens").asInt());

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        AiProperties props = new AiProperties(
                new AiProperties.OpenAi("test-key", baseUrl, 5000, null), null, null, null, null, null);
        new OpenAiClient(props, MAPPER, 5000, 1234).chatText("m", "시스템", "유저");
        assertEquals(1234, lastRequest.get().path("max_completion_tokens").asInt());
    }

    @Test
    void finish_reason이_length면_잘렸다는_이유로_OpenAiException을_던진다() {
        finishReason = "length";

        OpenAiException e = org.junit.jupiter.api.Assertions.assertThrows(
                OpenAiException.class, () -> client(null).chatJson("m", "시스템", "유저"));

        org.junit.jupiter.api.Assertions.assertTrue(e.getMessage().contains("잘림"), e.getMessage());
    }

    // ── 응답 JSON 추출 (json-mode와 무관하게 항상) ───────────────────────────────

    @Test
    void 코드블록으로_감싼_JSON을_벗겨낸다() {
        replyContent = "```json\n{\"title\":\"합\",\"n\":1}\n```";

        assertEquals("{\"title\":\"합\",\"n\":1}", client(true).chatJson("m", "s", "u"));
        assertEquals("{\"title\":\"합\",\"n\":1}", client(false).chatJson("m", "s", "u"));
    }

    @Test
    void 앞뒤_설명이_붙은_JSON은_첫_중괄호부터_마지막_중괄호까지만_남긴다() {
        replyContent = "네, 요청하신 결과입니다.\n{\"a\":{\"b\":2},\"c\":\"}\"}\n도움이 되길 바랍니다.";

        assertEquals("{\"a\":{\"b\":2},\"c\":\"}\"}", client(true).chatJson("m", "s", "u"));
    }

    @Test
    void 이미_깨끗한_JSON은_그대로_돌려준다() {
        replyContent = "{\"ok\":true}";

        assertEquals("{\"ok\":true}", client(true).chatJson("m", "s", "u"));
    }

    @Test
    void chatText는_응답을_가공하지_않는다() {
        replyContent = "```json\n{\"a\":1}\n```";

        assertEquals("```json\n{\"a\":1}\n```", client(true).chatText("m", "s", "u"));
    }

    @Test
    void 중괄호가_없으면_원문을_그대로_돌려준다() {
        assertEquals("JSON이 아님", OpenAiClient.extractJsonObject("JSON이 아님"));
        assertEquals("} 뒤에 { 가 오는 경우", OpenAiClient.extractJsonObject("} 뒤에 { 가 오는 경우"));
        assertTrue(OpenAiClient.extractJsonObject(null) == null);
    }
}
