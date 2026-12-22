package com.cocky.cockyserver.domain.round.service;

import com.cocky.cockyserver.ai.dto.ExampleIo;
import com.cocky.cockyserver.ai.dto.GeneratedProblem;
import com.cocky.cockyserver.ai.dto.GenerationItem;
import com.cocky.cockyserver.ai.dto.GenerationOutcome;
import com.cocky.cockyserver.ai.dto.GenerationRequest;
import com.cocky.cockyserver.ai.port.ProblemGenerator;
import com.cocky.cockyserver.domain.admin.entity.AiGenerationLog;
import com.cocky.cockyserver.domain.admin.repository.AiGenerationLogRepository;
import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.problem.entity.TestCase;
import com.cocky.cockyserver.domain.problem.repository.ProblemRepository;
import com.cocky.cockyserver.domain.problem.repository.TestCaseRepository;
import com.cocky.cockyserver.domain.round.RoundSubtypes;
import com.cocky.cockyserver.domain.round.TopicRotationPolicy;
import com.cocky.cockyserver.domain.round.dto.RoundGenerationResult;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.round.repository.RoundRepository;
import com.cocky.cockyserver.domain.topic.entity.Topic;
import com.cocky.cockyserver.domain.topic.repository.TopicRepository;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 매일 23시, 다음 날 회차 + 문제 9개를 자동 생성한다.
 *
 * <p>AI 생성 호출({@link ProblemGenerator#generate})은 초 단위로 걸릴 수 있어 DB
 * 트랜잭션 밖에서 수행한다 — {@code SubmissionService}와 같은 원칙(트랜잭션 안에서
 * 외부 API를 기다리면 커넥션 풀이 고갈된다). 다음 회차 계획 수립(짧은 읽기 트랜잭션)
 * → AI 호출(트랜잭션 밖) → 회차/문제/로그 저장(짧은 쓰기 트랜잭션) 순으로 쪼갠다.
 */
@Service
public class RoundSchedulerService {

    private static final Logger log = LoggerFactory.getLogger(RoundSchedulerService.class);

    /** problem.title 컬럼 길이. */
    private static final int MAX_TITLE_LENGTH = 200;

    /** 같은 주제의 최근 문제 몇 개까지 지문 유사도를 비교할지(주제 3바퀴 ≈ 27문제). */
    private static final int PAST_STATEMENT_LIMIT = 30;

    private final RoundRepository roundRepository;
    private final TopicRepository topicRepository;
    private final ProblemRepository problemRepository;
    private final TestCaseRepository testCaseRepository;
    private final AiGenerationLogRepository aiGenerationLogRepository;
    private final ProblemGenerator problemGenerator;
    private final Clock clock;
    private final AtomicBoolean generating = new AtomicBoolean(false);
    private final TransactionTemplate readOnlyTransaction;
    private final TransactionTemplate writeTransaction;

    public RoundSchedulerService(RoundRepository roundRepository, TopicRepository topicRepository,
                                 ProblemRepository problemRepository, TestCaseRepository testCaseRepository,
                                 AiGenerationLogRepository aiGenerationLogRepository,
                                 ProblemGenerator problemGenerator, Clock clock,
                                 PlatformTransactionManager transactionManager) {
        this.roundRepository = roundRepository;
        this.topicRepository = topicRepository;
        this.problemRepository = problemRepository;
        this.testCaseRepository = testCaseRepository;
        this.aiGenerationLogRepository = aiGenerationLogRepository;
        this.problemGenerator = problemGenerator;
        this.clock = clock;
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
        this.writeTransaction = new TransactionTemplate(transactionManager);
    }

    @Scheduled(cron = "0 0 23 * * *", zone = "Asia/Seoul")
    public void scheduledRoundGeneration() {
        triggerRoundGeneration();
    }

    /** 23시 생성에서 빠진 문제(일부 실패)를 한 번 더 채운다. 이미 9문제가 다 있으면 아무것도 하지 않는다. */
    @Scheduled(cron = "0 30 23 * * *", zone = "Asia/Seoul")
    public void scheduledFillMissing() {
        triggerRoundGeneration();
    }

    /** 날짜를 지정하지 않으면 내일 회차(일요일이면 스킵). 스케줄러 경로. */
    public RoundGenerationResult triggerRoundGeneration() {
        return triggerRoundGeneration(null);
    }

    /**
     * 실제 회차 생성 로직. 크론뿐 아니라 관리자 트리거 API·단위 테스트에서도 직접 호출한다.
     *
     * <p>{@code date}를 직접 넘기면 일요일·오늘 날짜도 만들 수 있다. 회차가 이미 있으면 빠진
     * 언어×난이도 조합만 채운다.
     */
    public RoundGenerationResult triggerRoundGeneration(LocalDate date) {
        LocalDate targetDate = date != null ? date : LocalDate.now(clock).plusDays(1);
        if (date == null && targetDate.getDayOfWeek() == DayOfWeek.SUNDAY) {
            log.info("스케줄러: {}는 일요일 — 출제 스킵", targetDate);
            return RoundGenerationResult.skipped(targetDate, "일요일은 출제/제출이 비활성입니다.");
        }

        // 23:00 생성이 길어져 23:30 보충과 겹치면 같은 조합이 두 번 만들어진다 — 동시에 하나만 돈다.
        if (!generating.compareAndSet(false, true)) {
            log.info("스케줄러: 이미 회차 생성이 진행 중 — {} 요청 스킵", targetDate);
            return RoundGenerationResult.skipped(targetDate, "다른 회차 생성이 진행 중입니다.");
        }
        try {
            return generateRound(targetDate);
        } finally {
            generating.set(false);
        }
    }

    private RoundGenerationResult generateRound(LocalDate targetDate) {
        Plan plan = readOnlyTransaction.execute(status -> planNextRound(targetDate));
        if (plan == null) {
            return RoundGenerationResult.skipped(targetDate, "해당 날짜 라운드가 이미 존재합니다.");
        }

        GenerationOutcome outcome;
        try {
            outcome = generate(plan);
        } catch (RuntimeException e) {
            // ai.port.ProblemGenerator 계약상 조합 단위 실패는 예외 없이
            // GenerationOutcome의 실패 항목(GenerationItem.failure)으로 흡수된다 — 여기까지 예외가 올라오면
            // 계약 밖의 상황(AI 모듈 버그 등)이므로 회차 생성을 중단하고 바로 드러낸다.
            log.error("스케줄러: 문제 생성기 호출 자체가 실패 — {} 회차 생성 중단", targetDate, e);
            return RoundGenerationResult.skipped(targetDate, "문제 생성기 호출 실패: " + e.getMessage());
        }

        try {
            return writeTransaction.execute(status -> persist(targetDate, plan, outcome));
        } catch (DataIntegrityViolationException e) {
            // 트랜잭션 안에서 삼키면 롤백 표시된 채 커밋돼 UnexpectedRollbackException이 난다 — 밖에서 잡는다.
            log.info("스케줄러: {} 라운드 저장 중 유니크 제약 위반 — 동시 실행으로 이미 생성됨", targetDate);
            return RoundGenerationResult.skipped(targetDate, "동시 실행으로 라운드가 이미 생성됨");
        }
    }

    /** 전체 조합이면 한 번에, 빠진 조합만 채우는 경우엔 조합별로 생성기를 호출한다. */
    private GenerationOutcome generate(Plan plan) {
        if (plan.missing() == null) {
            return problemGenerator.generate(GenerationRequest.fullRound(
                    plan.topic().getName(), plan.roundSubtype(), plan.pastTypes(), plan.pastStatements()));
        }
        List<GenerationItem> items = new ArrayList<>();
        for (Combo combo : plan.missing()) {
            GenerationRequest request = new GenerationRequest(
                    List.of(combo.language()), List.of(combo.difficulty()), plan.topic().getName(),
                    plan.roundSubtype(), plan.pastTypes(), plan.pastStatements(), plan.existingTitles());
            items.addAll(problemGenerator.generate(request).items());
        }
        return new GenerationOutcome(items);
    }

    /** 오늘 라운드 중복 여부 확인, 다음 주제 결정, pastTypes/pastStatements 수집 — 짧은 읽기 트랜잭션. */
    private Plan planNextRound(LocalDate targetDate) {
        Optional<Round> existing = roundRepository.findByRoundDate(targetDate);
        if (existing.isPresent()) {
            Round round = existing.get();
            if (problemRepository.existsByRoundId(round.getId())) {
                return planFillMissing(round);
            }
            // 재사용 판단: 비활성 + 문제 0개 = 이전 전체 실패로 남은 빈 회차. 활성인데 비어 있으면 건드리지 않는다.
            if (round.isActive()) {
                log.info("스케줄러: {} 라운드가 이미 존재 — 스킵", targetDate);
                return null;
            }
            log.info("스케줄러: {} 빈 비활성 회차(id={}) 재사용 — 문제 재생성", targetDate, round.getId());
            return buildPlan(round.getTopic(), round.getId());
        }

        int nextTopicOrder = roundRepository.findTopRoundWithProblemsBefore(targetDate)
                .map(prev -> TopicRotationPolicy.next(prev.getTopic().getTopicOrder()))
                .orElse(1);
        Topic topic = topicRepository.findByTopicOrder(nextTopicOrder)
                .orElseThrow(() -> new IllegalStateException(
                        "topicOrder=" + nextTopicOrder + "인 topic이 없습니다 — V5 시드 확인 필요"));
        return buildPlan(topic, null);
    }

    /** 이미 문제가 있는 회차: 9개 조합 중 빠진 것만 채운다. 다 있으면 null(스킵). */
    private Plan planFillMissing(Round round) {
        Set<Combo> present = problemRepository.findByRoundIdOrderByIdAsc(round.getId()).stream()
                .map(p -> new Combo(
                        com.cocky.cockyserver.ai.dto.Language.valueOf(p.getLanguage().name()),
                        com.cocky.cockyserver.ai.dto.Difficulty.valueOf(p.getDifficulty().name())))
                .collect(Collectors.toSet());
        List<Combo> missing = new ArrayList<>();
        for (com.cocky.cockyserver.ai.dto.Language lang : com.cocky.cockyserver.ai.dto.Language.values()) {
            for (com.cocky.cockyserver.ai.dto.Difficulty diff : com.cocky.cockyserver.ai.dto.Difficulty.values()) {
                Combo combo = new Combo(lang, diff);
                if (!present.contains(combo)) {
                    missing.add(combo);
                }
            }
        }
        if (missing.isEmpty()) {
            log.info("스케줄러: {} 라운드에 9문제가 모두 있음 — 스킵", round.getRoundDate());
            return null;
        }
        log.info("스케줄러: {} 라운드(id={})에 빠진 {}개 조합만 채움: {}", round.getRoundDate(), round.getId(),
                missing.size(), missing);
        Plan base = buildPlan(round.getTopic(), round.getId());
        String subtype = aiGenerationLogRepository.findFirstByRoundIdAndSubtypeIsNotNullOrderByIdAsc(round.getId())
                .map(AiGenerationLog::getSubtype)
                .orElse(base.roundSubtype());
        List<String> existingTitles = problemRepository.findByRoundIdOrderByIdAsc(round.getId()).stream()
                .map(Problem::getTitle)
                .toList();
        return new Plan(base.topic(), subtype, base.pastTypes(), base.pastStatements(), round.getId(), missing,
                existingTitles);
    }

    /** reusedRoundId가 null이면 새 회차, 아니면 해당 빈 회차를 재사용하는 계획. */
    private Plan buildPlan(Topic topic, Long reusedRoundId) {
        // 같은 주제의 지난 회차 기준 — 전체 최근 N건이 아니라서 8회차 전에 나온 유형·문제와도 비교된다.
        List<String> pastTypes = aiGenerationLogRepository.findSubtypesByTopicId(topic.getId());
        List<String> pastStatements = problemRepository
                .findRecentByTopicId(topic.getId(), PageRequest.of(0, PAST_STATEMENT_LIMIT)).stream()
                .map(Problem::getContent)
                .toList();

        String roundSubtype = pickRoundSubtype(topic, pastTypes);
        return new Plan(topic, roundSubtype, pastTypes, pastStatements, reusedRoundId, null, List.of());
    }

    private String pickRoundSubtype(Topic topic, List<String> pastTypes) {
        List<String> candidates = RoundSubtypes.CANDIDATES.get(topic.getTopicOrder());
        if (candidates == null || candidates.isEmpty()) {
            throw new IllegalStateException("topic '" + topic.getName() + "'(topic_order=" + topic.getTopicOrder()
                    + ")에 대한 roundSubtype 후보가 없습니다");
        }
        List<String> fresh = candidates.stream()
                .filter(candidate -> !pastTypes.contains(candidate))
                .toList();
        List<String> pool = fresh.isEmpty() ? candidates : fresh;
        return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    }

    /** 회차 생성 + 문제/테스트케이스/생성로그 저장 — 짧은 쓰기 트랜잭션. */
    private RoundGenerationResult persist(LocalDate targetDate, Plan plan, GenerationOutcome outcome) {
        List<GenerationItem> items = outcome.items();
        boolean anySuccess = items.stream().anyMatch(GenerationItem::success);

        // 전체 실패여도 회차는 비활성으로 저장해 실패 로그(round_id NOT NULL)를 남긴다.
        Round round;
        if (plan.reusedRoundId() != null) {
            // 영속 상태 엔티티를 다시 읽어 activate()가 커밋 시 반영되게 한다(planNextRound의 인스턴스는 분리됨).
            round = roundRepository.findById(plan.reusedRoundId())
                    .orElseThrow(() -> new IllegalStateException("재사용할 회차가 사라졌습니다: " + plan.reusedRoundId()));
            if (anySuccess) {
                round.activate();
            }
        } else {
            LocalDateTime openAt = targetDate.atStartOfDay();
            LocalDateTime closeAt = targetDate.atTime(23, 59, 59);
            round = new Round(plan.topic(), targetDate, openAt, closeAt);
            if (anySuccess) {
                round.activate();
            }
            roundRepository.save(round);
        }

        List<GenerationItem> failures = new ArrayList<>();
        int successCount = 0;
        for (int i = 0; i < items.size(); i++) {
            GenerationItem item = items.get(i);
            int sequenceNo = plan.missing() == null ? i + 1 : fullOrderSequence(item);
            String invalid = item.success() ? invalidReason(item.problem()) : null;
            if (invalid != null) {
                // 제목이 비었거나 길이 초과 — 이 문제만 실패로 남기고(다음 보충 시도에서 다시 채운다) 나머지는 저장한다.
                log.error("스케줄러: {} 회차 {}/{} 문제 저장 불가 — {}", targetDate, item.language(),
                        item.difficulty(), invalid);
                failures.add(GenerationItem.failure(item.language(), item.difficulty(), item.attempts(), invalid));
                aiGenerationLogRepository.save(AiGenerationLog.failure(round, sequenceNo, invalid, item.attempts(),
                        item.language().name(), item.difficulty().name()));
            } else if (item.success()) {
                saveSuccess(round, sequenceNo, item);
                successCount++;
            } else {
                failures.add(item);
                aiGenerationLogRepository.save(
                        AiGenerationLog.failure(round, sequenceNo, item.failReason(), item.attempts(),
                                item.language().name(), item.difficulty().name()));
            }
        }

        if (!failures.isEmpty()) {
            log.error("스케줄러: {} 회차 문제 생성 중 {}건 실패 - {}", targetDate, failures.size(),
                    failures.stream()
                            .map(f -> "%s/%s: %s".formatted(f.language(), f.difficulty(), f.failReason()))
                            .toList());
        }

        if (!anySuccess) {
            log.error("스케줄러: {} 회차 문제 생성 전체 실패 — 비활성 회차로 저장(실패 로그 {}건)", targetDate, failures.size());
            return RoundGenerationResult.skipped(targetDate, "전체 문제 생성 실패", 0, failures.size());
        }
        return RoundGenerationResult.completed(targetDate, successCount, failures.size());
    }

    /** 9개 조합 순서(언어 → 난이도)에서 이 항목의 sequence_no(1~9). */
    private static int fullOrderSequence(GenerationItem item) {
        return item.language().ordinal() * com.cocky.cockyserver.ai.dto.Difficulty.values().length
                + item.difficulty().ordinal() + 1;
    }

    private static String invalidReason(GeneratedProblem problem) {
        String title = problem.title();
        if (title == null || title.isBlank()) {
            return "문제 제목이 비어 있음";
        }
        if (title.length() > MAX_TITLE_LENGTH) {
            return "문제 제목이 " + MAX_TITLE_LENGTH + "자를 넘음(" + title.length() + "자)";
        }
        return null;
    }

    private void saveSuccess(Round round, int sequenceNo, GenerationItem item) {
        GeneratedProblem generated = item.problem();
        Problem problem = new Problem(round, generated.title(), generated.statement(),
                Language.valueOf(generated.language().name()),
                Difficulty.valueOf(generated.difficulty().name()),
                true);
        problemRepository.save(problem);

        // 지문에 공개되는 예제 1번만 sample. 나머지 예제와 숨김 테스트는 is_sample=false(채점 전용).
        List<ExampleIo> tests = generated.allTestCases();
        for (int i = 0; i < tests.size(); i++) {
            ExampleIo test = tests.get(i);
            testCaseRepository.save(new TestCase(problem, test.input(), test.output(), i == 0));
        }

        aiGenerationLogRepository.save(
                AiGenerationLog.success(round, problem, sequenceNo, generated.subtype(), item.attempts()));
    }

    private record Combo(com.cocky.cockyserver.ai.dto.Language language,
                         com.cocky.cockyserver.ai.dto.Difficulty difficulty) {
    }

    /**
     * reusedRoundId: 기존 회차를 재사용할 때만 non-null(전체 실패로 남은 빈 회차 또는 빠진 문제 보충).
     * missing: 빠진 조합만 채울 때의 대상 목록, null이면 9개 전체.
     */
    private record Plan(Topic topic, String roundSubtype, List<String> pastTypes, List<String> pastStatements,
                        Long reusedRoundId, List<Combo> missing, List<String> existingTitles) {
    }
}
