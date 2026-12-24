package com.cocky.cockyserver.domain.problem;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.ai.dto.Submission;
import com.cocky.cockyserver.domain.submission.dto.SubmissionResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * 숨김 테스트(입력·기대 출력)가 API 응답이나 AI 피드백 입력으로 새지 않는지 지키는 가드.
 * 새 코드가 테스트케이스를 읽어 응답으로 내보내면 이 테스트가 깨져서 리뷰에서 걸러진다.
 */
class HiddenTestExposureTest {

    private static final Path MAIN = Path.of("src/main/java/com/cocky/cockyserver");

    private static List<Path> javaFiles() throws IOException {
        try (Stream<Path> s = Files.walk(MAIN)) {
            return s.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    @Test
    void TestCaseRepository는_채점과_회차_생성에서만_쓴다() throws IOException {
        List<String> users = javaFiles().stream()
                .filter(p -> read(p).contains("TestCaseRepository"))
                .map(p -> p.getFileName().toString())
                .sorted().toList();

        assertThat(users).containsExactly("RoundSchedulerService.java", "SubmissionService.java",
                "TestCaseRepository.java");
    }

    @Test
    void dto_패키지의_응답_타입은_테스트케이스를_참조하지_않는다() throws IOException {
        List<String> leaking = javaFiles().stream()
                .filter(p -> unix(p).contains("/dto/"))
                .filter(p -> !unix(p).contains("/ai/dto/") && !unix(p).contains("/infra/"))
                .filter(p -> read(p).matches("(?s).*(TestCase|expectedOutput|hiddenTests).*"))
                .map(p -> p.getFileName().toString()).toList();

        assertThat(leaking).isEmpty();
    }

    @Test
    void 제출_응답은_통과_개수만_노출하고_입출력_필드가_없다() {
        List<String> fields = Arrays.stream(SubmissionResponse.class.getRecordComponents())
                .map(c -> c.getName()).collect(Collectors.toList());

        assertThat(fields).containsExactly("submissionId", "verdict", "score", "passedCount", "totalCount",
                "feedback");
    }

    @Test
    void AI_즉시_피드백_입력에_테스트케이스_입출력은_없다() {
        List<String> fields = Arrays.stream(Submission.class.getRecordComponents())
                .map(c -> c.getName()).collect(Collectors.toList());

        assertThat(fields).containsExactly("language", "difficulty", "problemStatement", "code",
                "judgeSummary", "compileOutput");
    }

    private static String unix(Path p) {
        return p.toString().replace(java.io.File.separatorChar, (char) 47);
    }

    private static String read(Path p) {
        try {
            return Files.readString(p);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
