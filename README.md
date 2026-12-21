# NRNL | NO RUN NO LIFE — Backend

> **🔥 마음을 불태워라 🔥**
>
> 러닝·복싱 운동 기록과 컨디션을 관리하고, 개인 맞춤형 AI 코칭과 운동 커뮤니티를 제공하는 웹 서비스입니다.

[Frontend Repository](https://github.com/kdongd/NRNL-Frontend) · [기술 블로그](https://kdongd.tistory.com/) · [Pull Requests](https://github.com/kdongd/NRNL-Backend/pulls?q=is%3Apr)

## 프로젝트 소개

평소 복싱을 하면서 운동 기록뿐 아니라 운동 후 컨디션까지 체계적으로 관리하고 싶어 시작한 개인 프로젝트입니다. 서비스 기획, 데이터베이스 설계, 백엔드와 프론트엔드 개발을 직접 진행했습니다.

운동 기록의 정확성, 사용자 간 데이터 격리, AI 호출 비용과 기존 API의 안정성, 실패한 작업의 복구까지 고려하여 개발하고 있습니다.

- **개발 기간:** 2026.05 ~ 진행 중
- **구성:** Spring Boot REST API + React 프론트엔드 + PostgreSQL
- **문서 기준:** 백엔드 `main` 브랜치

## 기술 스택

| 구분 | 기술 |
|---|---|
| Backend | Java 17, Spring Boot 3.5.14, Spring Web, Bean Validation |
| Security | Spring Security, JWT (JJWT), BCrypt, Google OAuth2 ID Token, Kakao OAuth |
| Persistence | Spring Data JPA, Hibernate, PostgreSQL, Flyway, HikariCP |
| AI | OpenAI API, 규칙 기반 상태 판정 |
| Documentation | Springdoc OpenAPI / Swagger UI |
| Test | JUnit 5, Mockito, Spring Security Test, MockMvc, Testcontainers |
| Build / Infra | Gradle, Docker, GitHub Actions, Supabase (PostgreSQL 연동 구성) |

> 실행 환경은 `build.gradle`, Dockerfile 및 CI 설정에 맞춰 Java 17을 사용합니다.

## 주요 기능

| 구분 | 구현 내용 |
|---|---|
| 회원 인증 | 이메일 회원가입·로그인, Google·Kakao 로그인, JWT, 리프레시 토큰 재발급, 로그아웃 |
| 계정·프로필 | 닉네임 설정 및 중복 검사, 신체 정보·운동 경력·목표 관리, Google 계정에 Kakao 연결 |
| 운동 기록 | 러닝·복싱 기록 등록·조회·수정·삭제, 회원별 날짜·종목 검색, 페이징·정렬 |
| 운동 컨디션 | RPE(운동 자각도), 통증 부위·강도, 만족도, 컨디션 관리 |
| 캘린더·통계 | 날짜별 운동 기록, 종목별 횟수·총 운동 시간, 월별 운동 횟수 집계 |
| AI 코칭 | 최근 운동·컨디션 기반 상태 판정, OpenAI 조언 생성, 코칭 캐시 및 최근 결과 조회 |
| 커뮤니티 | 게시글·댓글 CRUD, 제목·닉네임 검색, 내 글·내 댓글 조회, 게시글·댓글 좋아요 |
| 크루 | 생성·수정·삭제, 모집 상태, 검색·페이징, 가입 신청·승인·거절·취소, 탈퇴·강제퇴출, 크루장 권한 이전 |
| 주간 운동 리포트 | 회원별 지난주 운동 집계, 실패 회원 재처리, 완료된 결과 보존 |

커뮤니티·크루·Kakao 로그인·주간 리포트는 백엔드 구현 범위입니다. 프론트엔드 화면 연동 상태는 [Frontend README](https://github.com/kdongd/NRNL-Frontend)에서 별도로 확인할 수 있습니다.

## 시스템 구조

```mermaid
flowchart LR
    U[사용자] --> FE[React Frontend]
    FE -->|HTTP / JSON / JWT| API[Spring Boot REST API]
    API --> S[Spring Security]
    API --> W[운동·통계·커뮤니티·크루 서비스]
    API --> C[AI 코칭 서비스]
    W --> DB[(PostgreSQL)]
    C --> R[규칙 기반 상태 판정]
    C --> DB
    C -->|캐시 미스 / 데이터 충분| AI[OpenAI API]
    B[주간 리포트 스케줄러] --> DB
```

- 운동 엔티티에 JPA 단일 테이블 상속을 적용해 공통 속성과 러닝·복싱 유형별 정보를 관리합니다.
- 상태 판정과 외부 AI 호출을 분리해 AI가 실패하더라도 운동 상태 판정 결과를 반환합니다.
- Flyway 마이그레이션으로 DB 스키마 버전을 관리하고, Hibernate는 스키마를 검증합니다.

## 주요 기술적 문제 해결

아래 수치는 실제 서비스 사용자 트래픽이 아닌 각 PR에 기록된 테스트·개발 DB 측정 결과입니다.

| 문제 | 해결 | 검증 결과 |
|---|---|---|
| 운동 기록 증가에 따른 조회 지연 | 복합 인덱스와 마지막 컨디션 조회 쿼리 개선 | 최신 10건 **6.823 → 0.043 ms** |
| 동일 입력의 코칭 동시 요청 | SingleFlight로 중복 AI 호출 병합 | 20건 동시 요청 시 **20 → 1회** |
| 지연된 AI 응답이 일반 API에 영향 | 코칭 경로의 OSIV 제외, DB 트랜잭션과 외부 호출 분리 | GET p95 **5,520 → 13 ms** |
| 운동 변경 후 이전 코칭 노출 | 저장·수정·삭제 시 사용자 코칭 캐시 무효화 | 3개 변경 시나리오에서 재생성 검증 |
| 주간 리포트 도중 실패 | 처리 상태 저장, 회원별 트랜잭션, 미완료 행 재시도 | 중단 시 완료 6명 유지, 미완료 4명 처리 |

<details>
<summary>01. 운동 기록 조회 성능 개선 — PR #26</summary>

### 문제 및 원인

회원별 최신 운동 기록을 조회할 때 날짜순 인덱스가 없어 다량의 데이터를 읽고 정렬했습니다. 마지막 컨디션 ID 조회도 운동 테이블과의 조인이 필요했습니다. PostgreSQL EXPLAIN으로 실행 계획을 확인했습니다.

### 해결

- `(user_id, workout_date_time DESC)` 복합 인덱스 추가
- `workout_condition.user_id` 추가 및 기존 데이터 보정, NOT NULL 적용
- 회원별 컨디션 ID 조회용 인덱스 추가 및 조인 없는 쿼리 적용
- Flyway V11에서 스키마 변경 관리

### 측정 결과

개발 DB 전체 151,000건, 대상 회원 운동 기록 100,000건, 동일 조건 5회 측정 중간값입니다.

| 조회 | 개선 전 (ms) | 개선 후 (ms) |
|---|---:|---:|
| 최신 운동 10건 | 6.823 | 0.043 |
| 최근 30일 목록 | 6.869 | 0.049 |
| AI 코칭용 최근 운동 20건 | 6.428 | 0.067 |
| OFFSET 500 | 6.969 | 0.543 |
| 마지막 컨디션 ID | 25.369 | 0.042 |

최신 10건 조회 시간은 약 99.37% 감소했습니다. 반면 회원 기록 전체를 집계하는 COUNT·통계 조회는 큰 개선이 없었으며, 인덱스 갱신에 따른 쓰기 비용도 존재합니다.

[PR #26 — 운동 목록·코칭 조회 인덱스 추가](https://github.com/kdongd/NRNL-Backend/pull/26)

</details>

<details>
<summary>02. AI 코칭 중복 호출 방지 — PR #27</summary>

### 문제 및 해결

동일한 회원·마지막 컨디션에 대한 요청이 동시에 들어오면 캐시가 저장되기 전에 각 요청이 외부 모델을 호출했습니다.

- SingleFlight로 동일 키의 동시 작업을 하나로 병합
- 모델 호출 직전에 캐시 재확인
- 모델 호출과 캐시 저장을 완료한 뒤 대기 중인 요청에 결과 공유
- 모델 호출 실패 시 실패를 캐시에 저장하지 않고 상태 판정 결과와 함께 UNAVAILABLE 반환

```mermaid
flowchart LR
  A[동일 키 동시 요청 20건] --> S[SingleFlight]
  S --> C{캐시 존재?}
  C -->|아니오| M[모델 호출 1회]
  M --> D[결과 캐시 저장]
  C -->|예| R[기존 결과 재사용]
  D --> O[대기 요청 결과 공유]
  R --> O
```

가짜 모델 응답 300ms 조건에서 20건을 동시에 요청한 결과, 모델 호출이 20회에서 1회로 줄었습니다. 현재 SingleFlight는 단일 서버 인스턴스 안에서만 동작하며 대기 요청은 스레드를 점유합니다.

[PR #27 — 코칭 동시 요청 시 모델 호출 1번으로 합치기](https://github.com/kdongd/NRNL-Backend/pull/27)

</details>

<details>
<summary>03. 코칭 캐시 정합성 — PR #28</summary>

캐시 키는 회원 ID와 마지막 컨디션 ID를 기준으로 만들어졌기 때문에 컨디션이 바뀌지 않는 운동 수정·삭제·등록에서는 이전 결과가 반환될 수 있었습니다.

- 운동 기록 저장·수정·삭제 시 해당 회원의 캐시 삭제
- 영속성 컨텍스트가 자동으로 비워지는 삭제 쿼리의 특성을 고려하여 엔티티를 읽기 전에 캐시를 무효화
- 입력 변경 후 재요청 시 모델의 누적 호출 횟수가 1회에서 2회가 되는 세 가지 시나리오를 검증

날짜 경계 및 프로필 변경, 코칭 생성과 수정이 동시에 발생하는 경우는 아직 개선 과제입니다.

[PR #28 — 코칭 캐시 무효화](https://github.com/kdongd/NRNL-Backend/pull/28)

</details>

<details>
<summary>04. AI 대기로 인한 DB 커넥션 풀 고갈 개선 — PR #29</summary>

### 문제 및 해결

기존 OSIV(Open Session In View) 설정에서는 AI 응답을 기다리는 동안 DB 연결이 유지되어 HikariCP 커넥션 풀(5개)이 고갈되고 일반 운동 API도 대기했습니다.

- 기본 OSIV를 끄고 코칭 이외의 경로에만 기존 인터셉터를 등록
- 코칭 DB 조회·캐시 저장을 별도 트랜잭션으로 분리해 외부 AI 응답 대기 중 DB 연결을 오래 점유하지 않도록 구성
- 지연 로딩을 사용하는 다른 API에 영향을 주지 않도록 적용 범위를 제한

### 측정 결과

실제 애플리케이션 서버와 테스트 DB를 사용한 통합 테스트입니다. 커넥션 풀 5개, 가짜 AI 모델 응답 3초, 코칭 10건 동시 대기 조건입니다. p95는 전체 측정 요청 중 95%가 해당 시간 안에 응답했음을 의미합니다.

| 지표 | 개선 전 | 개선 후 |
|---|---:|---:|
| GET /workouts p95 | 5,520 ms | 13 ms |
| POST /workouts p95 | 5,518 ms | 13 ms |
| POST /coaching 최장 응답 | 6,116 ms | 3,098 ms |

코칭 부하가 없을 때 운동 API p95는 8ms였습니다. 실제 OpenAI 응답으로 측정한 결과는 아니며, 다량의 동시 코칭이 서버 요청 스레드를 모두 점유하는 문제는 별도 개선 과제입니다.

[PR #29 — 코칭 DB 연결 점유 분리](https://github.com/kdongd/NRNL-Backend/pull/29)

</details>

<details>
<summary>05. 주간 리포트 실패 복구 — PR #30</summary>

- `(user_id, week_start)` 유일 제약과 PENDING / DONE / FAILED 상태를 저장해 회원별·주별 중복 생성 방지
- 회원 한 명의 집계와 저장을 독립 트랜잭션으로 처리
- 매일 03:00(KST)에 지난주 리포트를 생성하며 DONE은 건너뛰고 미완료 회원을 재처리
- 월요일 00:00 이상, 다음 월요일 00:00 미만 기준으로 운동 횟수·시간·거리·운동일·종목별 횟수를 집계

10명 처리 중 7번째에서 중단한 테스트에서 앞서 완료된 6명의 결과가 유지되었고 재실행 시 4명만 처리했습니다. 중단 시도 포함 11회 처리이며 처음부터 수행할 경우의 비교값은 17회(계산값)입니다.

현재는 단일 서버와 지난주 재시도를 기준으로 하며, DONE 이후 소급 입력된 운동 기록 재계산 및 다중 서버 중복 작업 방지는 별도 개선 과제입니다. AI 문장 생성 및 리포트 화면은 이 PR 범위에 포함되지 않습니다.

[PR #30 — 주간 운동 리포트 생성 및 실패 복구](https://github.com/kdongd/NRNL-Backend/pull/30)

</details>

## 인증·데이터 정합성

- Spring Security + JWT 인증, BCrypt 비밀번호 해시, 리프레시 토큰 회전 및 HttpOnly 쿠키 기반 재발급
- 리프레시 토큰 원문 대신 해시 저장, 재사용 감지 시 토큰 계열 폐기
- 동일 리프레시 토큰을 사용한 동시 요청 2건 중 1건만 성공하고 토큰 계열이 폐기되는 것을 PostgreSQL 통합 테스트로 확인
- 게시글 좋아요에 회원·게시글 복합 유일 제약 및 중복 삽입 방지 적용: 동시 요청 10건 중 1건만 저장
- 회원별 운동 기록 접근 및 게시글·댓글 작성자 수정·삭제 권한 검증
- Kakao OAuth 인가 코드 교환, 서버에서 사용자 ID 확인, redirect URI 허용 목록 검증, 계정 연결 중복을 DB 제약으로 차단 ([PR #25](https://github.com/kdongd/NRNL-Backend/pull/25))
- 크루 신청과 멤버십 분리, 가입 승인 시 행 잠금과 정원·사용자당 크루 3개 한도 재검증, 중복 멤버십·대기 신청 DB 제약 적용 ([PR #24](https://github.com/kdongd/NRNL-Backend/pull/24))

## 주요 API

| Method | Endpoint | 설명 |
|---|---|---|
| POST | `/auth/signup`, `/auth/login` | 회원가입·로그인 |
| POST | `/auth/google`, `/auth/kakao` | 소셜 로그인 |
| POST | `/auth/refresh`, `/auth/logout` | 토큰 재발급·로그아웃 |
| GET / POST | `/users/me/login-links/kakao` | Kakao 연결 상태 조회·연결 |
| GET / PUT | `/users/me/nickname` | 닉네임 조회·수정 |
| GET | `/users/nicknames/availability` | 닉네임 중복 검사 |
| GET / POST / PUT | `/users/me/profile` | 회원 프로필 관리 |
| GET / POST | `/workouts` | 운동 기록 목록·등록 (캘린더 조회에도 사용) |
| GET / PUT / DELETE | `/workouts/{id}` | 기록 상세·수정·삭제 |
| GET / PUT | `/workouts/{workoutId}/condition` | 운동 컨디션 조회·저장 |
| GET | `/workouts/stats/by-type`, `/workouts/stats/monthly` | 운동 통계 |
| GET | `/coaching/assessment`, `/coaching/latest` | 상태 판정·최근 코칭 조회 |
| POST | `/coaching` | AI 코칭 생성 |
| GET / POST | `/community/posts` | 게시글 목록·작성 |
| GET | `/community/posts/search`, `/community/posts/me`, `/community/posts/users/{userId}` | 검색·작성자별 목록 |
| GET / PUT / DELETE | `/community/posts/{id}` | 게시글 조회·수정·삭제 |
| GET / POST | `/community/posts/{postId}/comments` | 댓글 조회·작성 |
| PUT / DELETE | `/community/posts/{postId}/comments/{commentId}` | 댓글 수정·삭제 |
| GET | `/community/comments/me` | 내 댓글 조회 |
| GET / POST / DELETE | `/community/posts/{postId}/likes` | 게시글 좋아요 조회·등록·취소 |
| GET / POST / DELETE | `/community/posts/{postId}/comments/{commentId}/likes` | 댓글 좋아요 조회·등록·취소 |
| GET / POST | `/crews` | 크루 목록·생성 |
| GET / PUT / DELETE | `/crews/{id}` | 크루 상세·수정·삭제 |
| GET / POST | `/crews/{id}/applications` | 가입 신청 목록·신청 |
| POST | `/crews/{id}/applications/{applicationId}/approve`, `/reject`, `/cancel` (동일 경로 접두사) | 승인·거절·취소 |
| GET | `/crews/{id}/members` | 크루원 조회 |
| DELETE | `/crews/{id}/members/me`, `/crews/{id}/members/{targetUserId}` | 탈퇴·퇴출 |
| PUT | `/crews/{id}/leader` | 크루장 권한 이전 |

상세 요청 형식 및 응답은 서버 실행 후 [Swagger UI](http://localhost:8080/swagger-ui/index.html)에서 확인할 수 있습니다. 주간 리포트는 HTTP API가 아닌 스케줄러 작업입니다.

## 프로젝트 구조

```text
src/main/
├── java/com/kdongd/nrnl/
│   ├── config/        # 설정, Swagger, 외부 API 및 OSIV
│   ├── controller/    # REST API
│   ├── domain/        # 운동·회원·코칭·커뮤니티·리포트 모델
│   ├── dto/           # 요청·응답 데이터
│   ├── exception/     # 공통 예외 응답
│   ├── repository/    # DB 쿼리와 JPA 접근
│   ├── scheduler/     # 리프레시 토큰 정리·주간 리포트
│   ├── security/      # JWT 및 소셜 인증
│   ├── service/       # 비즈니스 로직, 코칭 캐시 및 배치 작업
│   ├── validation/    # 입력 검증
│   └── crew/          # 크루 도메인·API·서비스·저장소
└── resources/
    ├── application.yml
    ├── application-prod.yml
    └── db/migration/  # Flyway V1 ~ V12
src/test/              # 단위·컨트롤러·PostgreSQL 통합 테스트
```

## 로컬 실행

### 1. 준비 사항

- Java 17, PostgreSQL, Git
- Docker Desktop (Testcontainers 통합 테스트 실행 시 필요)
- 기본 DB 접속 주소: `jdbc:postgresql://localhost:5432/norunnolife`

PostgreSQL을 먼저 실행하고 `norunnolife` 데이터베이스 및 접속 계정을 준비합니다. 별도의 PostgreSQL 서버를 사용한다면 `DB_URL`로 접속 주소를 지정합니다.

### 2. 환경 변수

IntelliJ의 Run Configuration 또는 셸 환경 변수에서 다음 값을 설정합니다.

| 변수 | 설정 내용 |
|---|---|
| `DB_URL` | JDBC URL (미지정 시 localhost:5432/norunnolife) |
| `DB_USERNAME` | DB 사용자명 (필수) |
| `DB_PASSWORD` | DB 비밀번호 (필수) |
| `JWT_SECRET` | 안전하게 생성한 충분한 길이의 JWT 서명 키 (필수, 최소 32바이트) |
| `GOOGLE_CLIENT_ID` | Google 로그인 연동 시 |
| `KAKAO_CLIENT_ID` | Kakao 로그인 연동 시 |
| `KAKAO_CLIENT_SECRET` | Kakao 앱의 설정에 맞게 지정 |
| `KAKAO_REDIRECT_URIS` | 허용할 Kakao 콜백 URI (기본 localhost:5173/auth/kakao/callback) |
| `OPENAI_API_KEY` | 실제 AI 코칭 호출 시 필요, prod 프로필에서는 필수 |

> 실제 비밀번호, 서명 키 및 API 키는 저장소에 커밋하지 않습니다.

### 3. 실행

```bash
./gradlew bootRun
```

- API: http://localhost:8080
- OpenAPI: http://localhost:8080/v3/api-docs
- Swagger UI: http://localhost:8080/swagger-ui/index.html

시작 시 Flyway가 DB에 연결하여 마이그레이션을 적용합니다. `flywayInitializer` 및 PostgreSQL `ConnectException`이 발생하면 DB 실행 상태, JDBC 주소·포트 및 실행 환경 변수를 먼저 확인합니다. 연결 문제를 해결하기 위해 기존 DB를 초기화하거나 Flyway를 임의로 비활성화할 필요는 없습니다.

## 테스트 및 CI

```bash
./gradlew test
./gradlew build
docker build -t nrnl-backend .
```

| 검증 범위 | 대표 테스트 |
|---|---|
| 인증 및 동시성 | AuthServiceRefreshConcurrencyIntegrationTest, AuthServiceSignupConcurrencyIntegrationTest, KakaoLoginIntegrationTest |
| 실제 PostgreSQL 쿼리 및 제약 | JpaWorkoutRepositoryPostgresTest, CommunityPostLikeRepositoryPostgresTest |
| 크루 승인 및 정책 | CrewServiceIntegrationTest, CrewSecurityTest |
| 코칭 중복 호출·캐시 정합성 | CoachingServiceConcurrencyTest, CoachingCacheFreshnessIntegrationTest |
| 코칭 API와 DB 연결 격리 | CoachingIsolationIntegrationTest |
| 주간 리포트 재처리 및 주 경계 | WeeklyReportServiceIntegrationTest |

- 단위 테스트 및 MockMvc 기반 REST API·인증/인가 검증
- Testcontainers 기반 PostgreSQL 통합 테스트 (Docker 실행 필요)
- GitHub Actions에서 main 대상 PR 및 push 시 Gradle build와 Docker 이미지 빌드 실행
- 운영 Docker 이미지는 Java 17, prod 프로필, Asia/Seoul 타임존으로 실행
- PR #24 당시 전체 356개 테스트(크루 34개 포함) 통과 기록이 있으며, 이후 PR #25~30의 추가 테스트 및 검증 결과는 각 PR에 기록되어 있습니다. 최신 전체 테스트 개수는 별도 측정 전까지 단정하지 않습니다.

[CI 실행 기록](https://github.com/kdongd/NRNL-Backend/actions/workflows/ci.yml)

## 개선 방향

- 코칭 캐시 키 개선, 동시 코칭 생성 허용량 제어 및 다중 인스턴스 대응
- 주간 리포트의 과거 실패 재처리 및 소급 기록 정책
- 프론트엔드의 커뮤니티·크루·계정 연결·주간 리포트 사용자 경험 개선
- 지속적인 통합 테스트, 운영 지표 및 서비스 안정성 개선
