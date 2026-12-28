package com.cocky.cockyserver.domain.submission.dto;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.submission.entity.Verdict;
import com.cocky.cockyserver.domain.submission.repository.SubmissionRepository.WrongNoteRow;
import com.cocky.cockyserver.global.i18n.ContentLang;
import java.time.LocalDateTime;

/**
 * solved는 문제의 마지막 제출이 AC인지. lastSubmissionId/lastSubmittedAt은 항상 가장 최근 "오답" 제출 기준이라
 * 오답 노트에서 틀린 코드를 다시 볼 수 있다. lastVerdict는 해결한 문제(solved=true)면 AC(최종 결과),
 * 미해결이면 가장 최근 오답의 verdict다 — 해결한 문제가 RE/WA로 보이지 않게 한다.
 */
public record WrongNoteResponse(
        Long problemId, String problemTitle, Difficulty difficulty, Verdict lastVerdict,
        Long lastSubmissionId, LocalDateTime lastSubmittedAt, boolean solved) {

    public static WrongNoteResponse from(WrongNoteRow row, ContentLang lang) {
        boolean solved = Boolean.TRUE.equals(row.getSolved());
        Verdict lastVerdict = solved ? Verdict.AC : row.getLastVerdict();
        return new WrongNoteResponse(row.getProblemId(), lang.pick(row.getProblemTitle(), row.getProblemTitleJa()), row.getDifficulty(),
                lastVerdict, row.getLastSubmissionId(), row.getLastSubmittedAt(), solved);
    }
}
