---
description: main 대비 바뀐 코드를 대화 기록 없이 새로 검토함 (고치지 않고 목록만)
disable-model-invocation: true
context: fork
background: false
allowed-tools: Bash(git diff *) Bash(git log *)
---
지금 브랜치가 main에 대해 바꾼 내용을 검토함. 코드는 고치지 않음.

1. CLAUDE.md를 읽고 그 규칙을 기준으로 삼음
2. `git diff origin/main...HEAD --stat`으로 범위를 보고, 필요한 파일만 `git diff origin/main...HEAD -- <파일>`로 읽음. 커밋 안 한 변경은 `git diff HEAD`로 함께 봄
3. 확인할 것
   - 비밀값이 코드, 설정, 로그, 커밋 메시지에 남는지
   - 계층 의존 방향, 서비스끼리 직접 호출, 트랜잭션 안 외부 호출, 타임아웃 누락
   - 버그, 빠진 테스트, 약해진 단언, 이슈 범위 밖 수정
4. 결과는 `파일:줄 — 문제 — 고칠 방향` 목록으로만. 문제가 없으면 "문제 없음" 한 줄
