package com.cocky.cockyserver.domain.problem.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cocky.cockyserver.domain.user.entity.Role;
import com.cocky.cockyserver.global.security.jwt.JwtProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

/** GET /api/v1/problems의 sort 파라미터 바인딩(ProblemSortConverter 자동 등록 포함)을 실제 MVC 설정으로 검증한다. */
@SpringBootTest
@AutoConfigureMockMvc
class ProblemControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtProvider jwtProvider;

    private String bearer;

    @BeforeEach
    void setUp() {
        bearer = "Bearer " + jwtProvider.generateAccessToken(2000L, Role.STUDENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"LATEST", "latest", "ACCURACY_ASC", "accuracy_desc", "accuracy,asc", "ACCURACY,DESC",
            "Accuracy,Desc", "createdAt,desc", "CREATEDAT,DESC"})
    void 정렬_값은_대소문자와_Spring_표기를_모두_받아_200이다(String sort) throws Exception {
        mockMvc.perform(get("/api/v1/problems").param("sort", sort).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void 알_수_없는_정렬은_400_INVALID_REQUEST다() throws Exception {
        mockMvc.perform(get("/api/v1/problems").param("sort", "accuracy,up")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }
}
