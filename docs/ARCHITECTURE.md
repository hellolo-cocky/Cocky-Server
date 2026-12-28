# 설계 규칙 요약

코드 주석이 근거로 드는 규칙을 레포 안에서 볼 수 있도록 정리한 문서다.

## 기술 선택
- DB는 MySQL만 쓴다. **Redis는 도입하지 않는다** (약 200명 규모에 불필요). 레이트리밋·AI 캐시는 프로세스 메모리(단일 인스턴스 전제).
- 인증은 JWT + localStorage. 토큰 계약(응답 포맷·만료 에러 코드)을 바꾸면 프론트와 맞춰야 한다.

## 채점 아키텍처
- 채점은 `JudgeService` 인터페이스(`domain.submission.judge`)로 추상화하고, `judge.engine`(`JUDGE_ENGINE`)으로 구현체를 고른다: `runner`(cocky-runner), `judge0`(Judge0) 또는 `stub`(기본, 항상 가짜 결과).
- 엔진 전용 코드(클라이언트, DTO 등)는 `infra.*` 패키지 안에만 둔다. 컨트롤러·도메인 서비스는 `JudgeService`에만 의존한다. 엔진 타입이 인터페이스 밖으로 새면 안 된다.
- `prod` 프로필에서는 stub이 기동 실패로 막힌다.
- 시간·메모리 제한은 문제별 컬럼이 없어 전 문제 공통값(`judge.default-*`)이며, 도메인 코드는 `JudgeService.defaultLimits()`로 읽는다.

## AI 모듈
- AI 모듈은 포트 인터페이스(`ai.port`) 뒤에 둔다. 도메인 코드는 구현체(실호출/데모)를 알 필요가 없다.
- 즉시 피드백 실패는 제출을 막지 않는다(피드백만 생략). 기간 총평 실패도 통계는 그대로 내려주고 총평만 null이다.
- 일본어 번역 실패는 조회를 막지 않는다(한국어 원문으로 응답하고 다음에 다시 시도). 숫자·변수명·출력 문구·섹션 제목이 원문과 다른 번역은 저장하지 않는다.
- 문제 생성은 조합(언어×난이도) 단위로 부분 실패를 허용하고 `ai_generation_log`에 남긴다.

## 기간 enum
- DB/랭킹: `global.entity.PeriodType`(TWO_DAY, WEEKLY, MONTHLY). AI 피드백: `ai.dto.Period`(ROUND, WEEKLY, MONTHLY). API용: `domain.feedback.FeedbackPeriod`. 이름이 비슷하니 섞지 않는다.

## 회차·주제
- 일요일을 뺀 매일 회차를 만든다. 주제는 **회차 단위**로 순환한다(`topic.topic_order` 1~8, 8~9일에 한 바퀴).
- 한 회차 = 주제 1개 + 문제 9개(언어 3 × 난이도 3).
