# Cocky-Server

COCKY(코딩실력 키우기) 백엔드. 소마고 재학생 대상 AI 코딩 배틀 플랫폼으로, AI가 회차마다 문제를 자동 생성하고 학생이 코드를 제출하면 채점·랭킹·AI 피드백을 제공한다.

- Java 21 · Spring Boot · JPA/Hibernate · Flyway · Gradle
- MySQL (Redis 미사용)
- 프론트: 별도 레포 `cocky-client`

## 로컬에서 실행하기

필요한 것: JDK 21, Docker.

```bash
# 1) DB 띄우기 (MySQL 8, 호스트 포트 13306, root/cocky, DB명 cocky)
docker compose -f compose.local.yaml up -d

# 2) 환경변수 파일 만들기 (모두 비워도 기동은 된다 — 아래 표 참고)
cp .env.example .env

# 3) 서버 실행 (포트 8080). .env 값은 bootRun이 환경변수로 주입한다.
./gradlew bootRun
```

- 기동 시 Flyway가 `src/main/resources/db/migration`의 마이그레이션을 자동 적용한다. 스키마 변경은 항상 새 `V{n}__*.sql`로 추가하고 기존 파일은 고치지 않는다.
- 헬스체크: `GET http://localhost:8080/api/v1/health`
- 테스트: `./gradlew test` (H2 인메모리, DB·외부 서버 불필요)
- SQL 로그를 보려면 `JPA_SHOW_SQL=true`.

### 아무것도 설정하지 않으면

| 구성 요소 | 기본 동작 |
|---|---|
| AI (문제 생성·피드백·익명 닉네임) | `OPENAI_API_KEY`가 비어 있으면 **데모 모드**(가짜 응답) |
| 채점 | `JUDGE_ENGINE` 기본 `stub` — 항상 AC/만점(제출 코드 첫 줄에 `//STUB:WA` 등을 쓰면 다른 결과 강제) |
| 로그인 | `DATAGSM_*`가 비어 있으면 signin 호출 시점에 에러 |

## 환경변수

| 이름 | 기본값 | 설명 |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | `localhost:13306` / `root` / `cocky` | MySQL 접속 |
| `JWT_SECRET_KEY` | 로컬 더미 | JWT 서명 키. **운영에서는 반드시 교체** |
| `JWT_ACCESS_EXPIRATION` / `JWT_REFRESH_EXPIRATION` | 1시간 / 14일 (ms) | 토큰 만료 |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | 허용 origin(콤마 구분) |
| `DATAGSM_CLIENT_ID` / `DATAGSM_CLIENT_SECRET` / `DATAGSM_REDIRECT_URI` | 없음 | DataGSM OAuth 로그인 |
| `ADMIN_EMAILS` | 없음 | 자동 가입 시 ADMIN 권한을 줄 이메일(콤마 구분) |
| `JUDGE_ENGINE` | `stub` | 채점 엔진: `stub` · `runner` |
| `RUNNER_URL` / `RUNNER_TOKEN` | 없음 | `runner`일 때 필수(비면 기동 실패) |
| `RUNNER_MAX_CONCURRENT` | `2` | runner 동시 채점 수. cocky-runner 쪽 설정과 같게 맞춘다 |
| `OPENAI_API_KEY` | 없음 | 비우면 AI 데모 모드 |
| `OPENAI_BASE_URL` | OpenAI | Claude 호환 엔드포인트 등으로 교체 가능 |
| `OPENAI_JSON_MODE` | `true` | Claude 호환 엔드포인트는 `false` |
| `OPENAI_MODEL_GENERATION` 외 4종 | `gpt-5.4-*` | 용도별 모델(`..._INSTANT_FEEDBACK`, `..._ROUND_FEEDBACK`, `..._WEEKLY_FEEDBACK`, `..._MONTHLY_FEEDBACK`) |
| `AI_EXECUTOR` | `local` | 문제 생성 시 정답 코드를 실행하는 방식(`local` · `demo`) |
| `AI_INSTANT_FEEDBACK_TIMEOUT_MS` / `AI_INSTANT_FEEDBACK_MAX_ATTEMPTS` | `10000` / `2` | 제출 직후 AI 피드백 타임아웃·총 시도 횟수 |
| `JPA_SHOW_SQL` | `false` | SQL 로그 출력 |

`prod` 프로필에서는 `stub` 엔진(미설정 포함)이 기동 실패로 처리된다.

## 구조 요약

```
com.cocky.cockyserver
├─ domain/    auth · user · problem · round · submission · run · feedback · ranking · topic · admin · post
├─ ai/        AI 모듈 (port 인터페이스 + OpenAI 구현 + 데모 구현)
├─ infra/     채점 엔진 어댑터 (runner · stub)
└─ global/    보안(JWT)·예외 처리·헬스체크 등 공통
```

### 회차 스케줄 (전부 Asia/Seoul)

- 매일 23:00 스케줄러가 **내일 회차**(주제 1개 + 문제 9개 = 언어 3 × 난이도 3)를 만들고, 23:30에 빠진 문제를 한 번 더 채운다. 일요일은 건너뛴다(관리자 API로 날짜를 지정하면 일요일도 가능).
- 회차는 당일 00:00 오픈 ~ 23:59:59 마감. 주제는 **회차 단위**로 `topic_order` 1~8을 순환한다.
- 수동 실행: `POST /api/v1/admin/scheduler/round-generation?date=YYYY-MM-DD` (ADMIN). 이미 있는 회차면 빠진 조합만 만든다.
- 매일 23:45에 번역이 없는 문제를 최신순으로 50개까지 일본어로 옮긴다. 바로 채우려면 `POST /api/v1/admin/scheduler/problem-translation?limit=10` (ADMIN, 최대 50).
- 일부 문제만 실패해도 성공분은 저장되고 실패는 `ai_generation_log`에 남는다(`GET /api/v1/admin/problem-generation-logs`).

### 채점 흐름

`POST /api/v1/submissions` → 분당 호출 제한 → 문제·회차 검증 → `JudgeService.judge()`(엔진은 `JUDGE_ENGINE`) → AI 즉시 피드백(같은 코드 재제출이면 이전 점수 재사용) → 점수 저장.
채점 엔진 코드는 `infra.*`에만 있고 나머지는 `JudgeService` 인터페이스에만 의존한다. `POST /api/v1/run`은 채점 없이 실행만 한다.
runner 자리가 없으면 대기열에서 기다리다 `JUDGE_BUSY`(503)로 응답한다.

### AI 모듈

`ai.port` 인터페이스(`ProblemGenerator`, `InstantFeedbackProvider`, `PeriodFeedbackProvider`, `NicknameGenerator`, `Translator`)에만 의존한다. `OPENAI_API_KEY` 유무로 실제 구현(`ai.service`)과 데모 구현(`ai.demo`) 중 하나가 빈으로 등록된다.

### 일본어 응답

`Accept-Language: ja` 요청에는 문제 제목·본문과 AI 피드백을 일본어로 내려준다. 번역이 없거나 실패하면 한국어를 그대로 준다.

- 문제: `problem.title_ja`·`content_ja`에 저장한 번역. 지문의 섹션 제목(`## 입력` 등)과 예제, 프로그램이 출력할 한국어 문구는 번역하지 않는다.
- 제출 피드백: `GET /submissions/{id}/feedback`을 일본어로 처음 볼 때 번역해 `submission.feedback_comment_ja`에 저장한다. 점수는 다시 매기지 않는다.
- 기간 총평: 처음부터 일본어로 만들고 한국어와 따로 캐시한다.

### 랭킹

마감된 기간은 스케줄러가 스냅샷으로 저장한다(회차 화~일 00:05, 주간 일요일 00:05, 월간 매월 1일 00:05). `GET /api/v1/rankings`는 **진행 중인 기간**을 제출에서 바로 집계하고, 진행 중인 기간이 없을 때만 최근 스냅샷을 쓴다. 같은 (사용자, 문제)는 마지막 제출만 집계한다.

## 배포

`develop` 브랜치에 push되면 GitHub Actions(`.github/workflows/ci.yml`)가 빌드·테스트 후 서버에 SSH로 접속해 `docker compose up -d --build --wait backend`를 실행한다. 서버가 헬스체크(`/api/v1/health`)를 통과하지 못하면 Actions가 실패한다. 배포용 `docker-compose.yml`과 `.env`는 현재 서버에만 있다.

PR은 `develop`을 대상으로 올리며, PR에서도 같은 CI(`./gradlew build`)가 돈다.
