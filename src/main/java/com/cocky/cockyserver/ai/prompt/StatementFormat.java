package com.cocky.cockyserver.ai.prompt;

import com.cocky.cockyserver.ai.dto.ExampleIo;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 생성 문제 지문 형식. 프론트가 지문에서 "예제 입력"/"예제 출력" 제목을 찾아 그 아래 값을 stdin/기대 출력으로
 * 쓰므로, 예제 섹션은 AI가 쓰지 않고 서버가 검증된 예제({@code verified.examples()})로 코드 블록 없이 직접 붙인다
 * ({@link #withExamples}). AI가 쓴 예제 섹션은 {@link #stripExampleSections}로 제거한다(코드 블록(```)이 섞이면
 * 프론트가 ```까지 stdin으로 보내 테스트 실행이 틀어진다). AI가 쓰는 필수 섹션은 입력·출력·제한 조건이며
 * 빠지면 {@link #missingSections}로 생성 실패(재시도) 처리한다.
 *
 * <p>마크다운 제목(`## 입력`) 또는 굵은 글씨(`**입력**`)로 시작하는 줄만 인정한다 — 본문 문장 속의
 * "입력은 ..." 같은 표현이 제목으로 오인되지 않게 한다. "입력"은 줄 시작 기준이라 "예제 입력"과 섞이지 않는다.
 */
public final class StatementFormat {

    /** AI가 지문에 써야 하는 필수 섹션 제목(표시용). 프롬프트의 형식 안내와 같은 순서·이름이어야 한다. */
    public static final List<String> REQUIRED_SECTIONS = List.of("입력", "출력", "제한 조건");

    private static final String HEADING_PREFIX = "^[ \\t]*(?:#{1,6}[ \\t]*|\\*\\*[ \\t]*)";

    private static final List<Pattern> PATTERNS = REQUIRED_SECTIONS.stream()
            .map(title -> Pattern.compile("(?m)" + HEADING_PREFIX + title.replace(" ", "\\s*")))
            .toList();

    private static final Pattern EXAMPLE_HEADING = Pattern.compile(HEADING_PREFIX + "예제\\s*(?:입력|출력)");
    private static final Pattern ANY_HEADING = Pattern.compile("^[ \\t]*(?:#{1,6}[ \\t]|\\*\\*)");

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

    /**
     * AI가 쓴 "예제 입력/출력" 섹션을 제거한다. 예제 제목 줄부터 다음 (예제가 아닌) 제목 줄 전까지 지우고,
     * 코드 펜스(```) 안은 제목처럼 보여도 본문으로 보고 통째로 지운다. 끝의 빈 줄은 정리한다.
     */
    public static String stripExampleSections(String statement) {
        if (statement == null) {
            return "";
        }
        StringBuilder kept = new StringBuilder();
        boolean skipping = false;
        boolean inFence = false;
        for (String line : statement.split("\\R", -1)) {
            boolean fence = line.strip().startsWith("```");
            if (skipping) {
                if (inFence) {
                    inFence = !fence;
                    continue;
                }
                if (fence) {
                    inFence = true;
                    continue;
                }
                if (EXAMPLE_HEADING.matcher(line).find()) {
                    continue;
                }
                if (!ANY_HEADING.matcher(line).find()) {
                    continue;
                }
                skipping = false; // 예제가 아닌 다음 섹션부터 다시 유지
            } else if (EXAMPLE_HEADING.matcher(line).find()) {
                skipping = true;
                continue;
            }
            kept.append(line).append('\n');
        }
        return kept.toString().stripTrailing();
    }

    /** 지문을 첫 예제 제목 앞까지(body)와 그 뒤 전부(examples, 앞의 줄바꿈 포함)로 나눈다. 둘을 이으면 원문이다. */
    public static Split splitExamples(String statement) {
        Matcher heading = Pattern.compile("(?m)\\s*" + EXAMPLE_HEADING.pattern()).matcher(statement);
        int at = heading.find() ? heading.start() : statement.length();
        return new Split(statement.substring(0, at), statement.substring(at));
    }

    public record Split(String body, String examples) {
    }

    /** 지문 끝에 "## 예제 입력 N"/"## 예제 출력 N"을 값만(코드 블록 없이) 붙인다. */
    public static String withExamples(String statement, List<ExampleIo> examples) {
        StringBuilder sb = new StringBuilder(statement == null ? "" : statement.stripTrailing());
        for (int i = 0; i < examples.size(); i++) {
            ExampleIo ex = examples.get(i);
            sb.append("\n\n## 예제 입력 ").append(i + 1).append('\n').append(trimEnd(ex.input()))
                    .append("\n\n## 예제 출력 ").append(i + 1).append('\n').append(trimEnd(ex.output()));
        }
        return sb.toString();
    }

    private static String trimEnd(String value) {
        return value == null ? "" : value.replace("\r\n", "\n").stripTrailing();
    }
}
