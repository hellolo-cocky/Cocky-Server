package com.cocky.cockyserver.global.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** 개별 핸들러가 없는 예외(404·405·403·그 외)도 {code, message} 형식으로 내려가는지 확인한다. */
class GlobalExceptionHandlerFallbackTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void 없는_경로는_404_NOT_FOUND() {
        ResponseEntity<ErrorResponse> res = handler.handleUnexpected(
                new NoResourceFoundException(HttpMethod.GET, "/api/v1", "nothing"));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(res.getBody().code()).isEqualTo("NOT_FOUND");
    }

    @Test
    void 허용하지_않는_메서드는_405_METHOD_NOT_ALLOWED() {
        ResponseEntity<ErrorResponse> res = handler.handleUnexpected(
                new HttpRequestMethodNotSupportedException("DELETE"));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(res.getBody().code()).isEqualTo("METHOD_NOT_ALLOWED");
    }

    @Test
    void 권한_부족은_403_FORBIDDEN() {
        ResponseEntity<ErrorResponse> res = handler.handleAccessDenied(new AccessDeniedException("x"));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(res.getBody().code()).isEqualTo("FORBIDDEN");
    }

    @Test
    void 처리하지_않은_예외는_500_INTERNAL_ERROR이고_내부_메시지를_숨긴다() {
        ResponseEntity<ErrorResponse> res = handler.handleUnexpected(new IllegalStateException("db password=secret"));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(res.getBody().code()).isEqualTo("INTERNAL_ERROR");
        assertThat(res.getBody().message()).doesNotContain("secret");
    }
}
