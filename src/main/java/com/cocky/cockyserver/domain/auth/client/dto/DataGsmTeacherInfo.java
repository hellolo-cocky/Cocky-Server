package com.cocky.cockyserver.domain.auth.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** DataGSM 사용자 정보 응답의 teacher 서브 객체. department는 소속 부서 코드다(예: GRADE). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DataGsmTeacherInfo(
        String name,
        String department
) {
}
