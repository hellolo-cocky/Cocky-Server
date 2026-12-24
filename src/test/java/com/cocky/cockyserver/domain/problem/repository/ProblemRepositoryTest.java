package com.cocky.cockyserver.domain.problem.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.topic.entity.Topic;
import com.cocky.cockyserver.global.config.ClockConfig;
import com.cocky.cockyserver.global.config.JpaAuditingConfig;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

@DataJpaTest
@Import({JpaAuditingConfig.class, ClockConfig.class})
class ProblemRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 7, 15, 12, 0);

    @Autowired
    private ProblemRepository problemRepository;

    @Autowired
    private EntityManager entityManager;

    /** topic.topic_order는 유니크라 헬퍼가 주제를 만들 때마다 순번을 올린다. */
    private int topicSeq = 0;

    private Round persistRound(LocalDateTime openAt, LocalDateTime closeAt) {
        Topic topic = new Topic("배열", ++topicSeq);
        entityManager.persist(topic);
        Round round = new Round(topic, LocalDate.of(2026, 7, 15), openAt, closeAt);
        entityManager.persist(round);
        return round;
    }

    private Problem persistProblem(Round round, String title, Language language, Difficulty difficulty) {
        Problem problem = new Problem(round, title, "내용", language, difficulty, false);
        entityManager.persist(problem);
        return problem;
    }

    @Test
    void excludesProblemsFromUnopenedRound() {
        Round openRound = persistRound(NOW.minusDays(1), NOW.plusDays(1));
        Round futureRound = persistRound(NOW.plusDays(1), NOW.plusDays(2));
        persistProblem(openRound, "공개된 문제", Language.PYTHON, Difficulty.EASY);
        persistProblem(futureRound, "미공개 문제", Language.PYTHON, Difficulty.EASY);

        Page<Problem> result = problemRepository.searchOpenOrderByLatest(
                NOW, null, null, null, PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getTitle()).isEqualTo("공개된 문제");
    }

    @Test
    void findOpenById는_공개_전_회차의_문제를_반환하지_않는다() {
        Round openRound = persistRound(NOW.minusDays(1), NOW.plusDays(1));
        Round futureRound = persistRound(NOW.plusDays(1), NOW.plusDays(2));
        Problem open = persistProblem(openRound, "공개된 문제", Language.PYTHON, Difficulty.EASY);
        Problem future = persistProblem(futureRound, "미공개 문제", Language.PYTHON, Difficulty.EASY);

        assertThat(problemRepository.findOpenById(open.getId(), NOW)).isPresent();
        assertThat(problemRepository.findOpenById(future.getId(), NOW)).isEmpty();
    }

    @Test
    void filtersByLanguageAndDifficulty() {
        Round round = persistRound(NOW.minusDays(1), NOW.plusDays(1));
        persistProblem(round, "파이썬 쉬움", Language.PYTHON, Difficulty.EASY);
        persistProblem(round, "자바 어려움", Language.JAVA, Difficulty.HARD);

        Page<Problem> result = problemRepository.searchOpenOrderByLatest(
                NOW, Language.JAVA, Difficulty.HARD, null, PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getTitle()).isEqualTo("자바 어려움");
    }

    @Test
    void ordersByDifficultyEasyToHard() {
        Round round = persistRound(NOW.minusDays(1), NOW.plusDays(1));
        persistProblem(round, "하드", Language.PYTHON, Difficulty.HARD);
        persistProblem(round, "이지", Language.PYTHON, Difficulty.EASY);
        persistProblem(round, "노멀", Language.PYTHON, Difficulty.NORMAL);

        Page<Problem> result = problemRepository.searchOpenOrderByDifficulty(
                NOW, null, null, null, PageRequest.of(0, 20));

        assertThat(result.getContent()).extracting(Problem::getDifficulty)
                .containsExactly(Difficulty.EASY, Difficulty.NORMAL, Difficulty.HARD);
    }

    @Test
    void 검색어의_퍼센트와_밑줄은_와일드카드가_아니라_문자_그대로_검색한다() {
        Round round = persistRound(NOW.minusDays(1), NOW.plusDays(1));
        Problem underscore = persistProblem(round, "a_b 문제", Language.PYTHON, Difficulty.EASY);
        Problem percent = persistProblem(round, "100% 확률", Language.PYTHON, Difficulty.EASY);
        persistProblem(round, "100점 문제", Language.PYTHON, Difficulty.EASY);
        persistProblem(round, "axb 문제", Language.PYTHON, Difficulty.EASY);

        assertThat(problemRepository.searchOpenAll(NOW, null, null, "_")).extracting(Problem::getId)
                .containsExactly(underscore.getId());
        assertThat(problemRepository.searchOpenAll(NOW, null, null, "100%")).extracting(Problem::getId)
                .containsExactly(percent.getId());
        assertThat(problemRepository.searchOpenOrderByLatest(NOW, null, null, "_", PageRequest.of(0, 20))
                .map(Problem::getId).getContent()).containsExactly(underscore.getId());
    }

    @Test
    void 숫자_keyword는_제목_일치와_problemId_일치를_함께_반환한다() {
        Round round = persistRound(NOW.minusDays(1), NOW.plusDays(1));
        Problem target = persistProblem(round, "그냥 문제", Language.PYTHON, Difficulty.EASY);
        Problem titled = persistProblem(round, "문제 " + target.getId() + "번 변형", Language.PYTHON, Difficulty.EASY);
        persistProblem(round, "무관한 문제", Language.PYTHON, Difficulty.EASY);
        String keyword = String.valueOf(target.getId());

        List<Long> latest = problemRepository.searchOpenOrderByLatest(
                NOW, null, null, keyword, PageRequest.of(0, 20)).map(Problem::getId).getContent();
        List<Long> all = problemRepository.searchOpenAll(NOW, null, null, keyword).stream()
                .map(Problem::getId).toList();
        List<Long> byDifficulty = problemRepository.searchOpenOrderByDifficulty(
                NOW, null, null, keyword, PageRequest.of(0, 20)).map(Problem::getId).getContent();

        assertThat(latest).containsExactlyInAnyOrder(target.getId(), titled.getId());
        assertThat(all).containsExactlyInAnyOrder(target.getId(), titled.getId());
        assertThat(byDifficulty).containsExactlyInAnyOrder(target.getId(), titled.getId());
    }

    @Test
    void 숫자가_아닌_keyword는_제목만_검색하고_id_일치는_공개_전_문제를_노출하지_않는다() {
        Round openRound = persistRound(NOW.minusDays(1), NOW.plusDays(1));
        Round futureRound = persistRound(NOW.plusDays(1), NOW.plusDays(2));
        persistProblem(openRound, "이진 탐색", Language.PYTHON, Difficulty.EASY);
        Problem future = persistProblem(futureRound, "미공개", Language.PYTHON, Difficulty.EASY);

        assertThat(problemRepository.searchOpenAll(NOW, null, null, "탐색")).hasSize(1);
        assertThat(problemRepository.searchOpenAll(NOW, null, null, String.valueOf(future.getId()))).isEmpty();
    }
}
