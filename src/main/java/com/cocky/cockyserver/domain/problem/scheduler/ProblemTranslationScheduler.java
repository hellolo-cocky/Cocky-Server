package com.cocky.cockyserver.domain.problem.scheduler;

import com.cocky.cockyserver.domain.problem.service.ProblemTranslationService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ProblemTranslationScheduler {

    /** 하루 9문제에 더해, 번역 기능이 생기기 전의 문제도 매일 조금씩 채운다. */
    private static final int NIGHTLY_LIMIT = 50;

    private final ProblemTranslationService problemTranslationService;

    /** 23:00 출제와 23:30 보충 다음, 문제가 공개되는 자정 전에 돈다. */
    @Scheduled(cron = "0 45 23 * * *", zone = "Asia/Seoul")
    public void scheduledProblemTranslation() {
        problemTranslationService.translateMissing(NIGHTLY_LIMIT);
    }
}
