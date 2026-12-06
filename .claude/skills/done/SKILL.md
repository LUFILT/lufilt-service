---
description: 이슈 작업을 마무리함. 빌드, 테스트를 확인하고 커밋함 (push, PR은 하지 않음)
disable-model-invocation: true
allowed-tools: Bash(./gradlew *) Bash(git status *) Bash(git diff *) Bash(git log *) Bash(git add *) Bash(git commit *)
---
지금 브랜치의 이슈 작업을 마무리함.

1. `./gradlew build 2>&1 | tail -50`으로 확인. 실패하면 고친 뒤 다시 확인 (테스트를 끄거나 단언을 약하게 바꾸지 않음)
   - web/을 바꿨으면 web/에서 `npm run verify`도 돌림
2. `git status`로 커밋할 파일을 확인. 이슈 범위 밖 파일이나 비밀값이 보이면 커밋하지 말고 알림
3. 커밋
   - 제목: `feat(api): 한국어 요약` 형식, 이슈 제목과 맞춤
   - 본문: `-m`을 항목마다 하나씩 써서 변경, 결정, 남은 일을 적음
   - 브랜치의 첫 커밋 제목, 본문이 PR 제목, 본문과 병합 커밋 메시지가 되므로 첫 커밋에 정리. 이미 커밋이 있으면 새 커밋 본문은 짧게
4. push, PR은 하지 않음. 마지막에 다음 순서를 한 줄로 안내: `/self-review` → `git ship`
