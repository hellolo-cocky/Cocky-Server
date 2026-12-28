package com.cocky.cockyserver.domain.submission.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.WrongNoteRow;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class WrongNoteResponseTest {

    private static WrongNoteRow row(Verdict lastWrong, boolean solved) {
        return new WrongNoteRow() {
            public Long getProblemId() { return 1L; }
            public String getProblemTitle() { return "t"; }
            public String getProblemTitleJa() { return null; }
            public Difficulty getDifficulty() { return Difficulty.EASY; }
            public Verdict getLastVerdict() { return lastWrong; }
            public Long getLastSubmissionId() { return 7L; }
            public LocalDateTime getLastSubmittedAt() { return LocalDateTime.of(2026, 12, 1, 10, 0); }
            public Boolean getSolved() { return solved; }
        };
    }

    @Test
    void 해결한_문제는_마지막_오답이_RE여도_AC로_내려준다() {
        WrongNoteResponse r = WrongNoteResponse.from(row(Verdict.RE, true), ContentLang.JA);
        assertThat(r.lastVerdict()).isEqualTo(Verdict.AC);
        assertThat(r.solved()).isTrue();
        assertThat(r.lastSubmissionId()).isEqualTo(7L); // 틀린 코드 다시 보기용 id는 유지
    }

    @Test
    void 미해결_문제는_마지막_오답_verdict_그대로() {
        WrongNoteResponse r = WrongNoteResponse.from(row(Verdict.TLE, false), ContentLang.JA);
        assertThat(r.lastVerdict()).isEqualTo(Verdict.TLE);
        assertThat(r.solved()).isFalse();
    }
}
