# LUFILT

소셜 트렌드(YouTube, Instagram) 수집, 판정 + LLM 기획(Studio) 웹 서비스. 모노레포, 서비스별 배포.

- `lufilt-pipeline`: 수집, Kafka 발행과 소비, 저장, 정제, 판정 Job
- `lufilt-api`: API, SSE 알림, Studio, 크레딧, 결제
- `lufilt-messaging`: outbox, 멱등 소비, 재시도, 기록 정리, 이벤트 봉투 (업무 코드, 토픽 이름, 오류 코드 금지)

## 패키지 구조
- `com.lufilt.<서비스>.<기능>.{domain,application,infra,web}`: 기능별 패키지 안에 계층을 둠
- 의존 방향: web, infra → application → domain (`ArchitectureTest`가 검사)
  - web: `XxxApi` 인터페이스(경로, 검증, 문서 애너테이션), `XxxController`(Api 구현, 서비스 호출만), 요청, 응답 DTO(`web/dto`). infra를 쓰지 않음
  - application: Service(트랜잭션, 유스케이스), `JpaRepository`를 상속한 Repository, JdbcClient용 Repository 인터페이스
  - domain: 엔티티(`@Entity`)와 도메인 규칙. `jakarta.persistence`만 허용, 스프링 금지
  - infra: JdbcClient Repository 구현, OpenFeign 클라이언트, Kafka, Redis, 스케줄러
- DTO는 도메인 객체와 분리. Controller는 엔티티를 그대로 응답하지 않음
- 서비스 모듈끼리는 의존하지 않음(공통은 `lufilt-messaging`만) (테스트의 testFixtures(project(":db"))는 예외)
- 토픽 이름, 오류 코드, 업무 시간대, 구조 규칙(ArchitectureTest), DB와 JPA 설정은 서비스마다 둠

## DB 접근
| 상황 | 쓰는 것 |
|---|---|
| 엔티티가 있는 표의 조회, 저장, 수정 | JpaRepository 메서드 |
| 엔티티가 있는 표의 조건부 UPDATE, DELETE (행 수만 받음) | JPA 네이티브 쿼리 (`@Modifying(flushAutomatically = true, clearAutomatically = true)`) |
| 엔티티가 없는 표, `RETURNING`으로 행 목록 받기, 대량 삭제 반복, `LISTEN`, `pg_notify` | JdbcClient (application 인터페이스 + infra 구현) |
- `clearAutomatically` 뒤에는 같은 트랜잭션의 다른 엔티티가 준영속이 됨. 수정은 쿼리 전에 끝냄
- 메시징(outbox, processed_event, 정리 작업)은 JdbcClient
- 스키마는 Flyway만 만듦. JPA는 `ddl-auto: validate`
- JPA와 JdbcClient는 같은 트랜잭션에 묶임(JpaTransactionManager). 한 서비스 메서드 안에서 섞어 써도 함께 커밋, 롤백됨

## 외부 API (OpenFeign)
- 외부 API(YouTube, Instagram, LLM, PG)에만 씀. 서비스끼리 HTTP 호출 금지는 그대로
- 트랜잭션 안에서 부르지 않음, 클라이언트마다 연결, 읽기 타임아웃 필수
- Feign 로그 수준 `FULL` 금지: URL의 `key=`, `Authorization` 헤더 값은 가리는 로거를 씀

## 설계 문서 (전체를 읽지 말 것)
- `docs/design/INDEX.md`에서 작업에 맞는 파일만 열고, 용어, 표, API는 먼저 `grep -rn "<키워드>" docs/design/`
- DB 표는 `docs/design/schema-map.md`에서 위치를 찾고 `db/migration/V1__init.sql`은 그 줄 범위만 읽음
- `docs/design/`은 원본(Claude Docs 설계서)에서 만든 파일이라 고치지 않음. 설계와 코드가 다르면 임의로 맞추지 말고 알릴 것

## 스택, 명령어
- Java 25, Spring Boot 4, PostgreSQL 18, Flyway, Kafka, Redis
- 모듈 테스트: `./gradlew :lufilt-api:test`
- 로컬 인프라: `docker compose up -d` (처음엔 `env.example`을 `.env`로 복사해 값을 채움)

## 프로젝트 규칙
- 자동 증가(순번) ID 금지. 새 행 ID는 `uuidv7()`, 외부 ID, 시각, 코드가 키인 표는 그 값을 키로 씀
- 다른 서비스 스키마는 `_v1` 뷰로만 읽음
- 요청 처리 중 다른 서비스 HTTP 호출 금지 (서비스 간은 Kafka, `_v1` 뷰만)
- 트렌드 조회 API는 미리 만든 스냅샷만 읽음(캐시 우선, 없으면 스냅샷 테이블), 요청 시점 집계 금지
  - 사용자 데이터(관심 목록, 크레딧, 프로젝트)는 DB 직접 조회 허용
- 트랜잭션 안에서 외부 API(YouTube, Instagram, LLM, PG) 호출 금지, 외부 호출엔 타임아웃 필수
- 시각은 UTC로 통일(JVM 기본 시간대, DB 세션, 로그). 앱은 main()에서 `LufiltTime.useUtcAsDefault()`, 테스트 JVM은 `-Duser.timezone=UTC`
  - 업무 시간대(Asia/Seoul)는 common의 상수 하나(`LufiltTime.BUSINESS_ZONE`, 어노테이션엔 `BUSINESS_ZONE_ID`)로만 씀
  - KST 기준 `@Scheduled` cron은 `zone = LufiltTime.BUSINESS_ZONE_ID`("Asia/Seoul") 명시 (JVM이 UTC면 cron도 UTC로 해석)
  - 인자 없는 `LocalDate.now()`, `LocalDateTime.now()` 금지 (ArchitectureTest가 검사)
  - API 응답 시각은 설계대로 +09:00으로 바꿔 내보냄(변환은 한 곳, 테스트로 확인)
- API 키, 비밀값은 코드, 커밋, 로그, 출력 어디에도 남기지 않음 (다른 모든 규칙보다 우선)
  - 값은 환경 변수로만 받고, 설정 파일엔 `${YOUTUBE_API_KEY}` 같은 자리 표시만
  - 비밀값을 담는 record, 클래스는 `toString()`을 재정의해 값 숨김 (record 기본 toString은 값을 그대로 출력)
  - 비밀값이 필요한 확인은 값 출력 대신 존재 여부만 확인
- 로그는 모두 남김(JSON, `traceId`, `eventId`), 단 비밀값은 `****`로 가리고 남김
  - 예) 외부 API 호출 로그: URL, 상태 코드, 소요 시간은 남기고, `key=` 파라미터, `Authorization` 헤더 값은 가림
- 테스트는 단위 테스트 기본: domain, application은 스프링 없이, 외부 연동은 가짜 구현으로
- 통합 테스트는 쿼리, Kafka 리스너, 동시성 검증에만, Testcontainers 실제 PG18, Kafka, Redis (H2 금지)
- 실패 테스트를 끄거나 단언을 약하게 바꿔 통과시키지 말 것
- 본 코드에서 `var` 금지(타입을 직접 씀). 테스트 코드는 허용
- 설정값은 `@ConfigurationProperties` record로 묶어 생성자로 받음(`@Value` 금지). 기본값은 `@DefaultValue`, 검증은 compact 생성자 
## 작업 방식
- 이슈 하나씩, 범위 밖 수정 금지
- 파일 3개 이상 바뀌면 계획 먼저
- 최상위에 새 파일, 폴더를 만들면 `.gitignore` 허용 목록에 `!/이름`을 추가 (기본은 모두 무시라 안 하면 커밋되지 않음)
- DB, 결제, 크레딧은 추측 금지, 질문할 것
- 빌드, 테스트 로그는 통째로 읽지 말고 실패 부분만 (예: `./gradlew test 2>&1 | tail -50`)
- 이슈를 마치면 결정, 후속 과제을 PR 본문에 정리 (다음 세션은 그것만 읽고 시작)
- 커밋: `feat(pipeline): 한국어 요약`, 커밋, 푸시, PR은 요청받았을 때만
- 커밋에서 Co-Authored-By 줄을 빼고 luciumdev만 남게 할 것 