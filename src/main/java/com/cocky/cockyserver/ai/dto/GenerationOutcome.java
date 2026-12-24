package com.cocky.cockyserver.ai.dto;

import java.util.List;

/**
 * 회차 생성 결과. 일부 조합이 실패해도 성공분은 보존해 반환한다.
 * 성공 항목은 저장 대상이고, 실패 항목은 ai_generation_log에 남아 관리자 로그 조회 API로 확인한다.
 */
public record GenerationOutcome(List<GenerationItem> items) {
}
