package com.cocky.cockyserver.ai;

import com.cocky.cockyserver.ai.client.OpenAiClient;
import com.cocky.cockyserver.ai.client.OpenAiException;
import com.cocky.cockyserver.ai.config.AiProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 운영 로그 "Error while extracting response for type [JsonNode] and content type
 * [application/octet-stream]"의 재현 테스트.
 *
 * <p>응답 헤더(200, Content-Type 없음 → Spring이 octet-stream으로 간주)는 왔는데 본문이
 * read timeout 안에 오지 않으면, 본문을 읽는 IOException(SocketTimeoutException)이 이 메시지로 감싸진다.
 * 즉 이 메시지는 Content-Type 문제가 아니라 본문 수신 중 I/O 실패(타임아웃 포함)를 뜻한다.
 */
class OpenAiClientContentTypeIT {

    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void 헤더는_왔는데_본문이_read_timeout_안에_안오면_octetStream_메시지로_감싸진다() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", exchange -> {
            try {
                exchange.sendResponseHeaders(200, 0); // chunked, Content-Type 없음
                exchange.getResponseBody().flush();   // 헤더만 먼저 내보내고 본문은 지연
                Thread.sleep(1_500);
            } catch (InterruptedException | IOException ignored) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        AiProperties props = new AiProperties(
                new AiProperties.OpenAi("test-key", baseUrl, 60_000), null, null, null, null, null);
        OpenAiClient client = new OpenAiClient(props, new ObjectMapper(), 300);

        OpenAiException e = org.junit.jupiter.api.Assertions.assertThrows(OpenAiException.class,
                () -> client.chatText("m", "s", "u"));

        assertTrue(e.getMessage().contains("Error while extracting response"), e.getMessage());
        assertTrue(e.getMessage().contains("application/octet-stream"), e.getMessage());
        assertTrue(e.isRetryable());
        assertInstanceOf(SocketTimeoutException.class, OpenAiClient.rootCause(e));
    }
}
