package com.cocky.cockyserver.global.health;

import java.sql.Connection;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 헬스체크. DB 연결을 하나 얻어 {@code isValid}로 확인하고, 안 되면 503을 돌려준다 — 그래야 DB가 끊겼을 때
 * Docker HEALTHCHECK와 배포 확인(--wait)이 정상으로 오해하지 않는다. 연결 풀이 고갈돼 연결을 못 얻는 경우도
 * 응답이 늦어지지 않도록 별도 스레드에서 확인하고 1초 안에 끝나지 않으면 DOWN으로 본다.
 */
@RestController
public class HealthCheckController {

    private static final Logger log = LoggerFactory.getLogger(HealthCheckController.class);
    private static final long TIMEOUT_MILLIS = 1000;

    private final DataSource dataSource;
    // 확인이 걸려 있는 동안 요청이 몰려도 스레드가 무한히 늘지 않게 작은 풀 + 작은 큐. 넘치면 DOWN으로 본다.
    private final ExecutorService checkExecutor = new ThreadPoolExecutor(
            1, 2, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<>(2), runnable -> {
                Thread thread = new Thread(runnable, "health-db-check");
                thread.setDaemon(true);
                return thread;
            });

    public HealthCheckController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping("/api/v1/health")
    public ResponseEntity<Map<String, String>> healthCheck() {
        if (isDatabaseUp()) {
            return ResponseEntity.ok(Map.of("status", "UP"));
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("status", "DOWN"));
    }

    private boolean isDatabaseUp() {
        Future<Boolean> check;
        try {
            check = checkExecutor.submit(() -> {
                try (Connection connection = dataSource.getConnection()) {
                    return connection.isValid(1);
                }
            });
        } catch (RuntimeException rejected) {
            log.warn("헬스체크: DB 확인 요청이 밀려 DOWN으로 처리합니다.");
            return false;
        }
        try {
            return check.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            check.cancel(true);
            return false;
        } catch (Exception e) {
            log.warn("헬스체크: DB 연결 확인 실패 — {}", e.toString());
            check.cancel(true);
            return false;
        }
    }
}
