package com.cocky.cockyserver.domain.problem.service;

import com.cocky.cockyserver.ai.dto.TranslatedProblem;
import com.cocky.cockyserver.ai.port.TranslationFailedException;
import com.cocky.cockyserver.ai.port.Translator;
import com.cocky.cockyserver.domain.problem.dto.ProblemTranslationResult;
import com.cocky.cockyserver.domain.problem.repository.ProblemRepository;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 번역이 없는 문제를 최신순으로 일본어로 옮겨 저장한다. 실패한 문제는 한국어로 보이고 다음 실행 때 다시 시도한다. */
@Service
public class ProblemTranslationService {

    private static final Logger log = LoggerFactory.getLogger(ProblemTranslationService.class);

    private final ProblemRepository problemRepository;
    private final Translator translator;
    private final TransactionTemplate readOnlyTransaction;
    private final TransactionTemplate writeTransaction;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public ProblemTranslationService(ProblemRepository problemRepository, Translator translator,
                                     PlatformTransactionManager transactionManager) {
        this.problemRepository = problemRepository;
        this.translator = translator;
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
        this.writeTransaction = new TransactionTemplate(transactionManager);
    }

    public ProblemTranslationResult translateMissing(int limit) {
        // 스케줄러와 관리자 실행이 겹치면 같은 문제를 두 번 번역해 비용만 든다.
        if (!running.compareAndSet(false, true)) {
            log.info("문제 번역이 이미 진행 중 — 요청 스킵");
            return new ProblemTranslationResult(0, 0, problemRepository.countByContentJaIsNull());
        }
        try {
            return translateAll(limit);
        } finally {
            running.set(false);
        }
    }

    private ProblemTranslationResult translateAll(int limit) {
        List<Target> targets = readOnlyTransaction.execute(status -> problemRepository
                .findByContentJaIsNullOrderByIdDesc(PageRequest.of(0, limit)).stream()
                .map(problem -> new Target(problem.getId(), problem.getTitle(), problem.getContent()))
                .toList());
        int translated = 0;
        int failed = 0;
        for (Target target : targets) {
            try {
                // AI 응답을 기다리는 동안 DB 커넥션을 잡지 않도록 트랜잭션 밖에서 부른다.
                TranslatedProblem result = translator.translateProblem(target.title(), target.content());
                writeTransaction.executeWithoutResult(status -> problemRepository.findById(target.id())
                        .ifPresent(problem -> problem.applyJapanese(result.title(), result.statement())));
                translated++;
            } catch (TranslationFailedException e) {
                failed++;
                log.warn("문제 번역 실패 — 한국어로 보여준다. problemId={}: {}", target.id(), e.getMessage());
                if (!e.isRetryable()) {
                    log.error("재시도할 수 없는 AI 오류라 남은 문제 번역을 중단한다.");
                    break;
                }
            }
        }
        long remaining = problemRepository.countByContentJaIsNull();
        log.info("문제 번역 완료 — 성공 {}, 실패 {}, 남음 {}", translated, failed, remaining);
        return new ProblemTranslationResult(translated, failed, remaining);
    }

    private record Target(Long id, String title, String content) {
    }
}
