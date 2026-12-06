---
description: 이슈 하나를 시작함. 브랜치를 만들고, 이슈와 필요한 설계만 읽어 계획을 보여 준 뒤 한 단계씩 같이 만듦
argument-hint: "<이슈 번호> [추가 요청]"
disable-model-invocation: true
allowed-tools: Bash(gh issue view *) Bash(gh issue develop *) Bash(git branch --show-current) Bash(git status *)
---
이슈 번호: $0
번호 뒤에 적은 말이 있으면 추가 요청으로 따름: $ARGUMENTS

1. `gh issue view $0`으로 목적, 할 일, 완료 기준을 읽음
2. 지금 브랜치가 main이면 `gh issue develop $0 --checkout --name <종류>/$0-<영문-설명>`으로 브랜치를 만들어 옮김
   - 종류는 이슈 제목 앞부분(feat, fix, chore, ci, docs), 설명은 영문 소문자 2~4단어를 하이픈으로 연결
3. 설계는 `docs/design/INDEX.md`와 `grep -rn`으로 이 이슈에 필요한 파일, 줄만 읽음 (설계서 전체를 읽지 않음)
4. 코드는 아직 고치지 않음. 계획을 짧게 보여 주고 승인을 기다림
   - 단계 목록: 한 단계는 클래스 하나와 그 테스트 정도
   - 단계마다 바꿀 파일과 이유
   - 설계와 다르거나 정해지지 않은 점 (DB, 결제, 크레딧은 추측하지 말고 질문)
5. 승인 뒤에는 한 번에 한 단계만 만듦
   - 파일은 하나씩 고치고, 여러 파일을 한 번에 몰아서 고치지 않음
   - 단계를 마치면 무엇을 왜 그렇게 짰는지 2~3줄로 설명하고, 그 단계 테스트만 돌린 뒤 "다음"을 기다림
   - 내가 수정을 거절하거나 다르게 하라고 하면 그 방향으로 다시 제안함
