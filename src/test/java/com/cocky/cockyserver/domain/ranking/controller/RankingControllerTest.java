package com.cocky.cockyserver.domain.ranking.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cocky.cockyserver.domain.ranking.service.RankingQueryService;
import com.cocky.cockyserver.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * GET /api/v1/rankings 슬라이스 테스트. standalone MockMvc라 Security 필터 체인을 타지 않으므로
 * (401이 먼저 나지 않음) 인증 처리 없이 GlobalExceptionHandler의 파라미터 누락 응답만 검증한다.
 */
class RankingControllerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new RankingController(mock(RankingQueryService.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void period_없이_호출하면_400과_code_message_형식이_내려온다() throws Exception {
        mockMvc.perform(get("/api/v1/rankings").param("scope", "SCHOOL"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("필수 파라미터 'period'가 없습니다."));
    }

    @Test
    void 내_행에만_isMe가_true이고_userId도_그대로_내려간다() throws Exception {
        RankingQueryService service = mock(RankingQueryService.class);
        when(service.getRankingView(any(), any())).thenReturn(new com.cocky.cockyserver.domain.ranking.dto.RankingView(
                java.util.List.of(
                        new com.cocky.cockyserver.domain.ranking.dto.RankingEntryResponse(
                                1, 7L, "나", new java.math.BigDecimal("90.00"), null, 3, false),
                        new com.cocky.cockyserver.domain.ranking.dto.RankingEntryResponse(
                                2, 8L, "남", new java.math.BigDecimal("80.00"), null, 2, false)),
                true, 5L, java.time.LocalDate.of(2026, 12, 22), null, null, null));
        com.cocky.cockyserver.global.security.UserPrincipal principal =
                new com.cocky.cockyserver.global.security.UserPrincipal(7L,
                        com.cocky.cockyserver.domain.user.entity.Role.STUDENT);
        MockMvc me = MockMvcBuilders.standaloneSetup(new RankingController(service))
                .setCustomArgumentResolvers(new org.springframework.web.method.support.HandlerMethodArgumentResolver() {
                    @Override
                    public boolean supportsParameter(org.springframework.core.MethodParameter parameter) {
                        return parameter.getParameterType().equals(
                                com.cocky.cockyserver.global.security.UserPrincipal.class);
                    }

                    @Override
                    public Object resolveArgument(org.springframework.core.MethodParameter parameter,
                            org.springframework.web.method.support.ModelAndViewContainer mavContainer,
                            org.springframework.web.context.request.NativeWebRequest webRequest,
                            org.springframework.web.bind.support.WebDataBinderFactory binderFactory) {
                        return principal;
                    }
                })
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        me.perform(get("/api/v1/rankings").param("period", "TWO_DAY").param("scope", "SCHOOL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rankings[0].isMe").value(true))
                .andExpect(jsonPath("$.rankings[0].userId").value(7))
                .andExpect(jsonPath("$.rankings[1].isMe").value(false))
                .andExpect(jsonPath("$.rankings[1].userId").value(8))
                .andExpect(jsonPath("$.live").value(true))
                .andExpect(jsonPath("$.roundId").value(5))
                .andExpect(jsonPath("$.roundDate").value("2026-12-22"));
    }

    @Test
    void 스냅샷이_없으면_200과_빈_rankings_배열을_내려준다() throws Exception {
        RankingQueryService service = mock(RankingQueryService.class);
        when(service.getRankingView(any(), any()))
                .thenReturn(com.cocky.cockyserver.domain.ranking.dto.RankingView.empty());
        MockMvc emptyMockMvc = MockMvcBuilders.standaloneSetup(new RankingController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        emptyMockMvc.perform(get("/api/v1/rankings").param("period", "TWO_DAY").param("scope", "SCHOOL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rankings").isArray())
                .andExpect(jsonPath("$.rankings").isEmpty());
    }
}
