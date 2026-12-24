package com.cocky.cockyserver.domain.problem.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProblemSortTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "LATEST|LATEST",
            "latest|LATEST",
            "ACCURACY_ASC|ACCURACY_ASC",
            "accuracy_desc|ACCURACY_DESC",
            "accuracy,asc|ACCURACY_ASC",
            "ACCURACY,DESC|ACCURACY_DESC",
            "Accuracy, Desc|ACCURACY_DESC",
            "  accuracy , asc  |ACCURACY_ASC",
            "createdAt,desc|LATEST",
            "CREATEDAT,DESC|LATEST",
            "createdAt, Desc|LATEST"
    })
    void 대소문자와_Spring_표기를_모두_받는다(String input, ProblemSort expected) {
        assertThat(ProblemSort.parse(input)).isEqualTo(expected);
    }

    @Test
    void 알_수_없는_값은_IllegalArgumentException이다() {
        assertThatThrownBy(() -> ProblemSort.parse("accuracy")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProblemSort.parse("accuracy,up")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProblemSort.parse("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProblemSort.parse("createdAt,asc")).isInstanceOf(IllegalArgumentException.class);
    }

    @org.junit.jupiter.api.Test
    void 탭이_섞인_값도_변환한다() {
        assertThat(ProblemSort.parse("accuracy ,"+"\t"+"desc")).isEqualTo(ProblemSort.ACCURACY_DESC);
        assertThat(ProblemSort.parse("accuracy"+"\t,"+"\tdesc")).isEqualTo(ProblemSort.ACCURACY_DESC);
    }

    @org.junit.jupiter.api.Test
    void 터키어_로케일에서도_i가_바뀌지_않는다() {
        java.util.Locale original = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"));
            assertThat(ProblemSort.parse("difficulty")).isEqualTo(ProblemSort.DIFFICULTY);
        } finally {
            java.util.Locale.setDefault(original);
        }
    }
}
