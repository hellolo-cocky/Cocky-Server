package com.cocky.cockyserver.domain.submission.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.submission.entity.Submission;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class SubmissionFeedbackResponseTest {

    private Submission submission() {
        return new Submission(null, null, Language.PYTHON, "print(1)", false);
    }

    @Test
    void 점수가_없으면_FAILED이고_그대로_200으로_내려간다() {
        SubmissionFeedbackResponse response = SubmissionFeedbackResponse.from(submission());

        assertThat(response.status()).isEqualTo("FAILED");
        assertThat(response.timeComplexityScore()).isNull();
        assertThat(response.comment()).isNull();
    }

    @Test
    void 세_점수가_모두_있으면_READY다() {
        Submission submission = submission();
        submission.applyFeedback(new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("10.00"), "좋아요");

        assertThat(SubmissionFeedbackResponse.from(submission).status()).isEqualTo("READY");
    }
}
