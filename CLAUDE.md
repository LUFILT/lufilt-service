# LUFILT

소셜 트렌드(YouTube, Instagram) 수집, 판정과 LLM 기획(Studio) 웹 서비스. 모노레포에서 서비스별로 배포함.

## 모듈
| 모듈 | 역할 |
|---|---|
| `lufilt-pipeline` | 수집, 저장, 정제, 판정 Job, Kafka 발행과 소비 |
| `lufilt-api` | 공개 API, SSE 알림, Studio, 크레딧, 결제 |
| `lufilt-messaging` | outbox, 멱등 소비, 재시도, 기록 정리, 이벤트 봉투. 업무 코드, 토픽 이름, 오류 코드는 두지 않음 |
| `db` | Flyway 마이그레이션(`db/migration/V1__init.sql`), 운영 마이그레이션 `Migrate`, 테스트용 `MigratedPostgres` |

- 서비스 모듈끼리 의존하지 않음. 공통 코드는 `lufilt-messaging`만(테스트의 `testFixtures(project(":db"))`는 예외)
- 서비스마다 따로 둠: 토픽 이름, 오류 코드, `LufiltTime`, 구조 규칙(`ArchitectureTest`), DB와 JPA 설정

## 기본 구성
- 기본 구성은 기능 이슈와 상관없이 처음부터 모두 넣어 둠. 직접 만들기 전에 표준 라이브러리, 스프링 기능으로 되는지 먼저 확인
- 두 서비스 공통: web(webmvc), actuator, validation, data-jpa, jdbc, kafka, RestClient(HTTP Service Client), Resilience4j(서킷 브레이커), 추적(micrometer tracing + OpenTelemetry bridge), configuration-processor, Lombok, postgresql
- lufilt-api만: security, OAuth2 resource server(JWT 검증), OAuth2 client(소셜 로그인)
- 버전은 `gradle/libs.versions.toml`에서만 정함. 스프링 계열은 Spring Boot BOM, Resilience4j는 Resilience4j BOM. Spring Cloud는 쓰지 않음
- `annotationProcessor` 경로는 `implementation`의 BOM을 물려받지 않아 `platform(...)`을 따로 붙임

## 계층
- 패키지: `com.lufilt.<서비스>.<기능>.{web,application,domain,infra}`
- 의존 방향: web과 infra는 application을, application은 domain을 씀(`ArchitectureTest`가 검사)

| 계층 | 두는 것 | 하지 않음 |
|---|---|---|
| web | `XxxApi` 인터페이스(경로, 검증, 문서), `XxxController`(Api 구현, 서비스 호출만), 요청과 응답 DTO(`web/dto`) | infra 사용, 엔티티를 그대로 응답 |
| application | Service(트랜잭션, 유스케이스), `JpaRepository` 상속 Repository, JdbcClient Repository 인터페이스 | |
| domain | 엔티티(`@Entity`)와 도메인 규칙 | 스프링 사용(`jakarta.persistence`만 허용) |
| infra | JdbcClient Repository 구현, HTTP Service Client(`@HttpExchange`), Kafka, Redis, 스케줄러 | |

- 폴더를 열면 무엇만 있는지 보이게 둠
  - 예외는 그 계층의 `exception` 하위 패키지(예: `collection.application.exception`), 요청과 응답 DTO는 `web/dto`
  - 그 밖의 종류는 이름(`~Repository`, `~Client`, `~Result`, `~Config`, `~Properties`)으로 구분. 한 폴더에 10개가 넘으면 같은 종류끼리 하위 폴더로 나눔
- 업무 기능이 아닌 서비스 전체 기능은 기능 이름 패키지에 둠(계층 없음): api의 `error`(오류 응답), `security`, `apidoc`, 두 서비스의 `time`
  - `common`, `util`처럼 기능을 말하지 않는 이름은 쓰지 않음
  - 외부 API 호출의 결과(`FetchOutcome`: 받음 `FetchResult`, 건너뜀 `FetchSkipped`)와 실패(`ExternalApiException`)는 플랫폼 공통이라 수집 공통 기능(`collection.application`)에 둠. 건너뜀은 정상 흐름이라 예외가 아니라 반환값

## DB 접근
| 상황 | 쓰는 것 |
|---|---|
| 엔티티가 있는 표의 조회, 저장, 수정 | JpaRepository 메서드 |
| 엔티티가 있는 표의 조건부 UPDATE, DELETE(행 수만 받음) | JPA 네이티브 쿼리(`@Modifying(flushAutomatically = true, clearAutomatically = true)`) |
| 엔티티가 없는 표, `RETURNING`으로 행 목록 받기, 대량 삭제 반복, `LISTEN`, `pg_notify` | JdbcClient(application 인터페이스 + infra 구현) |

- `clearAutomatically` 뒤에는 같은 트랜잭션의 다른 엔티티가 준영속이 됨. 수정은 쿼리 전에 끝냄
- 메시징(outbox, processed_event, 정리 작업)은 JdbcClient
- JPA와 JdbcClient는 같은 트랜잭션에 묶임(JpaTransactionManager). 한 메서드에서 섞어 써도 함께 커밋, 롤백됨
- 스키마는 Flyway만 만듦. JPA는 `ddl-auto: validate`
- 자동 증가(순번) ID 금지. 새 행은 `uuidv7()`, 외부 ID, 시각, 코드가 키인 표는 그 값을 키로 씀

## 서비스 간 연동 (설계 arch-1.11)
- 이벤트(Kafka)와 내부 API(`/internal/v1`, HTTP Service Client)로만 연동함. 다른 서비스 DB에는 권한이 없음(뷰 포함)
- 내부 API는 Traefik에 등록하지 않음. NetworkPolicy로 정해진 서비스 Pod만 부름
- 호출 규칙: 타임아웃(연결 1초, 읽기 2초), 서킷 브레이커, 재시도는 GET만 1회, 동시 호출 제한, traceId 헤더 전파
- 사용자 요청 중에 부를 때는 캐시까지 둠. 실패하면 503 `UPSTREAM_UNAVAILABLE`(reasonCode `PIPELINE_UNAVAILABLE`)
- 응답은 필드를 더하기만 함(빼거나 뜻을 바꾸면 `/internal/v2`). 받는 쪽은 모르는 필드를 무시함
- 요청, 응답 DTO는 부르는 쪽에 따로 둠(공통 모듈로 빼지 않음)

## 트렌드 조회
- 미리 만든 결과만 읽고 요청 시점에 집계하지 않음(내부 API 포함)
- lufilt-api 목록: `round-analyzed`를 받을 때 내부 API로 받아 Pod 메모리에 둠
- lufilt-api 상세: 요청 중 내부 API + Redis 캐시(키에 roundAt)
- 사용자 데이터(관심 목록, 크레딧, 프로젝트)는 lufilt-api DB에서 바로 조회함

## 외부 API (HTTP Service Client)
- 대상: YouTube, Instagram, LLM, PG. OpenFeign은 쓰지 않음(Spring Cloud 2022.0.0부터 기능 완료 상태)
- 인터페이스는 `@HttpExchange`, 등록은 `@ImportHttpServices(group)`, 주소와 타임아웃은 `spring.http.serviceclient.<그룹>`
- 키 헤더, 로그 인터셉터는 그룹마다 `RestClientHttpServiceGroupConfigurer`로 붙임. 오류 응답은 기본 예외(`RestClientResponseException`)로 받아 재시도가 끝난 뒤 한 번만 분류함
- 트랜잭션 안에서 부르지 않음. 그룹마다 연결, 읽기 타임아웃 필수
- 재시도는 스프링 코어(`RetryTemplate`, `@Retryable`), 동시 호출 제한은 `@ConcurrencyLimit`, 서킷 브레이커만 Resilience4j
- 재시도 대상은 5xx(`HttpServerErrorException`)와 연결 실패, 시간 초과(`ResourceAccessException`)
- 호출 로그는 `ExternalApiLogInterceptor`: 헤더는 남기지 않고 URL의 `key=` 값은 가림

## 시간
- UTC로 통일(JVM 기본 시간대, DB 세션, 로그). main()에서 `LufiltTime.useUtcAsDefault()`, 테스트 JVM은 `-Duser.timezone=UTC`
- 업무 시간대(Asia/Seoul)는 각 서비스 `time.LufiltTime`의 `BUSINESS_ZONE`(애너테이션엔 `BUSINESS_ZONE_ID`)으로만 씀
- KST 기준 `@Scheduled` cron은 `zone = LufiltTime.BUSINESS_ZONE_ID`를 씀(안 쓰면 UTC로 해석됨)
- 인자 없는 `LocalDate.now()`, `LocalDateTime.now()` 금지(`ArchitectureTest`가 검사)
- API 응답 시각은 +09:00으로 바꿔 내보냄. 변환은 한 곳에서 하고 테스트로 확인

## 비밀값과 로그
- API 키, 비밀값은 코드, 커밋, 로그, 출력 어디에도 남기지 않음. 다른 모든 규칙보다 우선
  - 값은 환경 변수로만 받음. 설정 파일엔 `${YOUTUBE_API_KEY}` 같은 자리 표시만
  - 확인이 필요하면 값 대신 존재 여부만 봄
- 로그는 모두 남김. JSON은 `logging.structured.format.console: logstash`, `traceId`는 추적이 MDC에 넣음(직접 MDC를 다루지 않음). 비밀값만 `****`로 가림
- Kafka 발행과 소비, RestClient 호출은 observation으로 traceId를 이어 붙임
  - 예) 외부 API 호출: URL, 상태 코드, 소요 시간은 남기고 `key=`, `Authorization` 값은 가림

## 테스트
- 단위 테스트가 기본: domain, application은 스프링 없이, 외부 연동은 가짜 구현으로
- 통합 테스트는 쿼리, Kafka 리스너, 동시성 검증에만. Testcontainers로 실제 PG18, Kafka, Redis(H2 금지)
- 실패 테스트를 끄거나 단언을 약하게 바꿔 통과시키지 않음

## 코드 스타일
- 본 코드에서 `var` 금지(테스트는 허용)
- 설정값은 `@ConfigurationProperties` record로 받음(`@Value` 금지). 기본값은 `@DefaultValue`
- 설정 검증은 `@Validated`와 검증 애너테이션(`@NotBlank`, `@Positive`, `@DurationMin` 등). 여러 필드를 함께 보는 규칙만 compact 생성자
- 빈 등록은 `@Bean`보다 `@Component` 계열
- 주입받는 빈에 null 검사를 쓰지 않음(`Objects.requireNonNull` 금지). 업무 인자의 null 검사는 Lombok `@NonNull`
- 생성자는 필드 대입만 함. 검증, 계산은 메서드로 뺌

### Lombok
| 대상 | 쓰는 것 | 쓰지 않는 것 |
|---|---|---|
| 빈(Service, Repository 구현 등) | `@RequiredArgsConstructor`(`@Qualifier`는 필드에, lombok.config가 옮김), `@Slf4j` | 손으로 쓴 대입 생성자, `LoggerFactory.getLogger` |
| 엔티티 | `@Getter`, `@NoArgsConstructor(access = AccessLevel.PROTECTED)`, ID를 뺀 생성자에 `@Builder` | `@Setter`, `@Data`, `@ToString`, `@EqualsAndHashCode`, 클래스에 `@Builder`, `@AllArgsConstructor` |
| record | 비밀값 필드에 `@ToString.Exclude`, 인자가 많으면 `@Builder` | getter, toString을 손으로 씀 |

### 이름
| 역할 | 형식 | 예 |
|---|---|---|
| API 요청 | `~Request` | `CreateUserRequest` |
| API 응답 | `~Response` | `UserResponse` |
| 데이터 전달 | `~Dto` | `UserDto` |
| 설정값 바인딩 | `~Properties` | `YouTubeProperties` |
| 이벤트 | `~Event` | `VideoCollectedEvent` |
| 명령 | `~Command` | `CollectVideoCommand` |
| 조회 조건 | `~Query` | `TrendSearchQuery` |
| 처리 결과 | `~Result` | `AnalysisResult` |
| 값 객체 | 도메인 명사 | `Money`, `Email`, `VideoId` |
| 외부 API 응답 | `~Response` | `YouTubeResponse` |

- Repository의 SQL은 필드로 미리 만들지 않고 해당 메서드 안에 바로 씀
- 패키지, 모듈 이름은 명사
- 주석, 커밋, PR 글에 가운뎃점을 쓰지 않음(쉼표로)

## 설계 문서 (전체를 읽지 말 것)
- `docs/design/INDEX.md`에서 작업에 맞는 파일만 열고, 용어, 표, API는 먼저 `grep -rn "<키워드>" docs/design/`
- DB 표는 `docs/design/schema-map.md`에서 위치를 찾고 `V1__init.sql`은 그 줄 범위만 읽음
- `docs/design/`은 원본(Claude Docs 설계서)에서 만든 파일이라 고치지 않음. 설계와 코드가 다르면 임의로 맞추지 말고 알림

## 스택과 명령어
- Java 25, Spring Boot 4, PostgreSQL 18, Flyway, Kafka, Redis
- 모듈 테스트: `./gradlew :lufilt-api:test`
- 로컬 인프라: `docker compose up -d`(처음엔 `env.example`을 `.env`로 복사해 값을 채움)

## 작업 방식
- 작업 범위는 이슈 하나가 아니라 기능 묶음(같이 배포되는 이슈들). 설계는 묶음과 이후 소스(YouTube, Instagram, NAVER 등)까지 보고 정함
  - 새 타입, 설정을 만들 때 다른 소스, 다른 이슈도 똑같이 쓰는지 먼저 보고 공통이면 공통 위치에 둠
  - 지금 작업과 관련 없는 코드는 바꾸지 않음
- 코드를 바꾸기 전에 계획(바꿀 파일과 내용)을 말하고 확인받음
- 설계를 제안할 때는 그 설계가 따르거나 어기는 규칙과 그 결과를 함께 알리고 선택지를 줌
- DB, 결제, 크레딧은 추측하지 말고 질문
- 최상위에 새 파일, 폴더를 만들면 `.gitignore` 허용 목록에 `!/이름` 추가(기본은 모두 무시)
- 빌드, 테스트 로그는 실패 부분만 읽음(예: `./gradlew test 2>&1 | tail -50`)
- 이슈를 마치면 결정과 후속 과제를 PR 본문에 정리(다음 세션은 그것만 읽고 시작)
- 커밋 메시지는 `feat(pipeline): 한국어 요약` 형식. 커밋, 푸시, PR은 요청받았을 때만
- 표준 라이브러리, 스프링 기능 대신 직접 만들 때는 왜 표준을 쓰지 않는지 먼저 말하고 확인받음
- 커밋은 단계마다 로컬에서, 푸시와 PR은 기능 묶음(배포 가능한 단위)이 끝났을 때 한 번. 작은 설정, 문서 수정은 진행 중인 브랜치에 얹음
