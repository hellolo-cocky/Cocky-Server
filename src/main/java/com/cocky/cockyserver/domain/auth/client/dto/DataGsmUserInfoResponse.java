package com.cocky.cockyserver.domain.auth.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * DataGSM 사용자 정보 응답(GET /userinfo).
 * objectType(STUDENT/TEACHER)에 따라 student와 teacher 중 하나만 채워진다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DataGsmUserInfoResponse(
        Long id,
        String email,
        String role,
        String status,
        String objectType,
        Boolean isStudent,
        DataGsmStudentInfo student,
        DataGsmTeacherInfo teacher
) {
}