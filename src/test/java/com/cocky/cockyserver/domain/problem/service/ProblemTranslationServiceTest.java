package com.cocky.cockyserver.domain.problem.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cocky.cockyserver.ai.dto.TranslatedProblem;
import com.cocky.cockyserver.ai.port.TranslationFailedException;
import com.cocky.cockyserver.ai.port.Translator;
import com.cocky.cockyserver.domain.problem.dto.ProblemTranslationResult;
import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.problem.repository.ProblemRepository;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

class ProblemTranslationServiceTest {

    private final ProblemRepository problems = mock(ProblemRepository.class);
    private final Translator translator = mock(Translator.class);
    private final ProblemTranslationService service = new ProblemTranslationService(
            problems, translator, mock(PlatformTransactionManager.class));

    private final Problem newer = problem(2L, "새 문제");
    private final Problem older = problem(1L, "옛 문제");

    private Problem problem(Long id, String title) {
        Problem problem = new Problem(null, title, "내용", Language.PYTHON, Difficulty.EASY, true);
        ReflectionTestUtils.setField(problem, "id", id);
        when(problems.findById(id)).thenReturn(Optional.of(problem));
        return problem;
    }

    @BeforeEach
    void setUp() {
        when(problems.findByContentJaIsNullOrderByIdDesc(any())).thenReturn(List.of(newer, older));
    }

    @Test
    void 한_문제가_실패해도_나머지는_번역해_저장한다() {
        when(translator.translateProblem(eq("새 문제"), any()))
                .thenThrow(new TranslationFailedException("형식", null, true));
        when(translator.translateProblem("옛 문제", "내용"))
                .thenReturn(new TranslatedProblem("古い問題", "内容です"));
        when(problems.countByContentJaIsNull()).thenReturn(1L);

        assertThat(service.translateMissing(10)).isEqualTo(new ProblemTranslationResult(1, 1, 1));
        assertThat(older.getTitle(ContentLang.JA)).isEqualTo("古い問題");
        assertThat(older.getTitle(ContentLang.KO)).isEqualTo("옛 문제");
        assertThat(newer.getTitle(ContentLang.JA)).isEqualTo("새 문제");
    }

    @Test
    void 재시도할_수_없는_오류면_남은_문제는_부르지_않는다() {
        when(translator.translateProblem(any(), any()))
                .thenThrow(new TranslationFailedException("크레딧 소진", null, false));

        assertThat(service.translateMissing(10).failed()).isEqualTo(1);
        verify(translator, never()).translateProblem(eq("옛 문제"), any());
    }
}
