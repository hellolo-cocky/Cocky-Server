package com.cocky.cockyserver.domain.submission.dto;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.WrongNoteRow;
import java.time.LocalDateTime;

/** last*는 가장 최근 "오답" 제출 기준, solved는 문제의 마지막 제출이 AC인지. */
public record WrongNoteResponse(
        Long problemId, String problemTitle, Difficulty difficulty, Verdict lastVerdict,
        Long lastSubmissionId, LocalDateTime lastSubmittedAt, boolean solved) {

    public static WrongNoteResponse from(WrongNoteRow row) {
        return new WrongNoteResponse(row.getProblemId(), row.getProblemTitle(), row.getDifficulty(),
                row.getLastVerdict(), row.getLastSubmissionId(), row.getLastSubmittedAt(), row.getSolved());
    }
}
