---
paths:
  - "**/db/migration/**"
  - "**/infra/**/*.java"
  - "**/application/**/*.java"
  - "**/src/test/**"
---

# DB 규칙

- 마이그레이션: 업무 DDL은 `V1__init.sql`, `V2`는 Spring Batch 메타 테이블, 새 변경은 `V3`부터. 운영 DB 생성 후엔 적용된 파일 수정 금지
  - 표를 추가, 변경하면 `java scripts/SchemaMap.java`로 `docs/design/schema-map.md`를 다시 생성
- Flyway는 `lufilt_migrator`로 PreSync Job에서만 실행. 서비스 앱은 Flyway 끄고(`spring.flyway.enabled=false`) 자기 역할 권한만 사용
- JPA를 쓰는 경우 `ddl-auto`는 `validate`
- 대량 저장은 JDBC 배치 upsert
- UUIDv7은 순서 커서로 쓰지 않음 (같은 행 잠금 안에서 만드는 원장, 프로젝트 버전 목록만 예외)
- 추가만: `credit_ledger`, `audit_log`, `dict_entry` / UPDATE 금지: `forecast`, `forecast_result`, `state_change`, `project_version`
- 주제 정규화 키 조회는 `topic_alias`로만
- 주제 병합은 ACTIVE 주제로만, 기존 `merged_into`도 함께 갱신
- 관심 목록 100개 한도: 사용자 행 `FOR UPDATE` 후 검사
- 잠금 순서(결제, 환불, 크레딧 공통): 주문 → 지갑 → 지급분 → 예약
  - Studio는 예약(트랜잭션) → LLM 호출(트랜잭션 밖) → 정산(트랜잭션)
- 통합 테스트: 앱은 서비스 역할 계정으로 연결(슈퍼유저면 권한 오류를 못 잡음), 테스트 날짜의 일 파티션은 `lufilt_ensure_daily_partitions`로 먼저 생성
