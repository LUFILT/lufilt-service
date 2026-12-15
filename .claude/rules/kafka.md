---
paths:
  - "lufilt-collector/**/*.java"
  - "lufilt-worker/**/*.java"
  - "lufilt-api/**/*.java"
  - "lufilt-messaging/**/*.java"
---

# Kafka 규칙

- 메시지는 공통 이벤트 봉투 사용, 소비자는 `eventId`로 중복 제거
- 수집 토픽: 묶음 리스너 + 실패 건은 DB `failed_event` 재시도
- 그 밖의 토픽: 레코드 리스너 + 재시도 토픽 + DLT
- 처리 실패를 로그만 남기고 커밋하지 말 것
- 실시간 회차 값은 잠정치: 일 판정 Job 입력으로 쓰지 않음
