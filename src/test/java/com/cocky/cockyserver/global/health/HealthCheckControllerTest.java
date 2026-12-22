package com.cocky.cockyserver.global.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class HealthCheckControllerTest {

    private final DataSource dataSource = mock(DataSource.class);
    private final Connection connection = mock(Connection.class);

    @Test
    void DB_연결이_유효하면_200_UP이다() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(1)).thenReturn(true);

        var response = new HealthCheckController(dataSource).healthCheck();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "UP");
    }

    @Test
    void 연결이_유효하지_않으면_503_DOWN이다() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(1)).thenReturn(false);

        var response = new HealthCheckController(dataSource).healthCheck();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).containsEntry("status", "DOWN");
    }

    @Test
    void 연결을_얻지_못하면_503이다() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("Communications link failure"));

        assertThat(new HealthCheckController(dataSource).healthCheck().getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void 확인이_1초_안에_끝나지_않으면_503이다() throws Exception {
        when(dataSource.getConnection()).thenAnswer(invocation -> {
            Thread.sleep(3000);
            return connection;
        });

        long start = System.nanoTime();
        var response = new HealthCheckController(dataSource).healthCheck();
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(elapsedMs).isLessThan(2500);
    }
}
