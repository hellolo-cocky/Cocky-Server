package com.cocky.cockyserver.ai.prompt;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 생성 문제 지문의 필수 섹션 검증. 프론트가 지문에서 "예제 입력"/"예제 출력" 제목을 찾아 테스트 실행
 * 예제를 채우므로, 제목이 빠진 지문은 저장하지 않고 생성 실패(재시도)로 처리한다.
 *
 * <p>마크다운 제목(`## 입력`) 또는 굵은 글씨(`**입력**`)로 시작하는 줄만 인정한다 — 본문 문장 속의
 * "입력은 ..." 같은 표현이 제목으로 오인되지 않게 한다. "입력"은 줄 시작 기준이라 "예제 입력"과 섞이지 않는다.
 */
public final class StatementFormat {

    /** 필수 섹션 제목(표시용). 프롬프트의 형식 안내와 같은 순서·이름이어야 한다. */
    public static final List<String> REQUIRED_SECTIONS = List.of("입력", "출력", "제한 조건", "예제 입력", "예제 출력");

    private static final List<Pattern> PATTERNS = REQUIRED_SECTIONS.stream()
            .map(title -> Pattern.compile(
                    "(?m)^[ \\t]*(?:#{1,6}[ \\t]*|\\*\\*[ \\t]*)" + title.replace(" ", "\\s*")))
            .toList();

    private StatementFormat() {
    }

    /** 지문에 없는 필수 섹션 이름들. 비어 있으면 형식 통과. */
    public static List<String> missingSections(String statement) {
        List<String> missing = new ArrayList<>();
        String text = statement == null ? "" : statement;
        for (int i = 0; i < PATTERNS.size(); i++) {
            if (!PATTERNS.get(i).matcher(text).find()) {
                missing.add(REQUIRED_SECTIONS.get(i));
            }
        }
        return missing;
    }
}
