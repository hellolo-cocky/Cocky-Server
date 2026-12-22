package com.cocky.cockyserver.domain.topic.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.cocky.cockyserver.domain.problem.entity.Difficulty;
import com.cocky.cockyserver.domain.problem.entity.Language;
import com.cocky.cockyserver.domain.problem.entity.Problem;
import com.cocky.cockyserver.domain.problem.repository.ProblemRepository;
import com.cocky.cockyserver.domain.round.entity.Round;
import com.cocky.cockyserver.domain.round.repository.RoundRepository;
import com.cocky.cockyserver.domain.topic.dto.TopicResponse;
import com.cocky.cockyserver.domain.topic.entity.Topic;
import com.cocky.cockyserver.domain.topic.repository.TopicRepository;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 실제 트랜잭션으로 도는 테스트 — 열린 회차가 없을 때 예외를 같은 트랜잭션에서 잡으면
 * UnexpectedRollbackException(500)이 나던 문제의 회귀 방지. Mock 테스트로는 잡히지 않는다.
 */
@SpringBootTest
class TopicServiceTransactionTest {

    @Autowired
    private TopicService topicService;
    @Autowired
    private TopicRepository topicRepository;
    @Autowired
    private RoundRepository roundRepository;
    @Autowired
    private ProblemRepository problemRepository;

    @Test
    void 열린_회차가_없으면_200으로_가장_최근_회차의_주제를_돌려준다() {
        Topic topic = topicRepository.save(new Topic("트랜잭션테스트주제", 99));
        LocalDate date = LocalDate.of(2020, 1, 6);
        Round round = roundRepository.save(new Round(topic, date, date.atStartOfDay(), date.atTime(23, 59, 59)));
        problemRepository.save(new Problem(round, "t", "c", Language.PYTHON, Difficulty.EASY, true));

        TopicResponse response = topicService.getCurrentTopic();

        assertEquals(99, response.topicOrder());
    }
}
