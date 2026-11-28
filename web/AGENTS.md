# LUFILT 프론트엔드 개발 규칙

React 18 · TypeScript strict · Vite · Spring Boot 4 REST/SSE · S3/CloudFront

## 1. 작업 기준

- 작업 전 관련 설계, 기존 코드, 테스트, 하위 AGENTS.md를 확인한다. API 계약은 [최신 시스템 설계서](docs/system-architecture-api-erd.pdf), UI는 [Signal Editorial](docs/SIGNAL_EDITORIAL.md)과 [UI 아키텍처](docs/UI_ARCHITECTURE.md)를 기준으로 한다. [v41(2) 와이어프레임](docs/wireframe-v41.html)은 정보 구조와 기능의 회귀 기준이며, 승인된 최신 UI가 시각적으로 우선한다. 이전 설계서(2026-11-26, 67쪽)는 최신 계약과 충돌하지 않는 범위에서 참고한다.
- 실제 API·필드·권한·산식을 추측하지 않는다. 명세와 구현이 충돌하거나 미확정이면 근거와 영향을 보고한다. 미정 기능은 준비 중으로 표시한다.
- 요청 범위만 수정하고 기존 사용자 변경을 보존한다. 대규모 리팩터링, 의존성 추가·교체, 계약·브랜드·인프라 변경은 영향과 이유를 설명하고 승인받는다.
- 승인 없는 커밋·push·배포·파괴적 명령·비밀 정보 접근 및 출력을 금지한다. `package.json`, lockfile, TS/ESLint 설정과 기존 도구를 우선한다.
- 완료 전 [CODE_REVIEW.md](CODE_REVIEW.md)의 관련 항목을 자체 검수한다. 설계 및 코드 규칙을 검사 통과 목적으로 완화하지 않는다.

## 2. 코드 구조와 타입

```text
src/
├── app/       # 앱 초기화, Provider, 라우팅
├── pages/     # 화면 조합, 기능 연결
├── features/  # 기능별 components, hooks, api, types, utils, styles
├── shared/    # 공통 ui, api, hooks, utils, styles
└── dev/       # 개발 전용 합성 API transport
```

- 의존성은 `app → pages → features → shared` 방향을 유지한다. 역방향·순환 참조 및 타 feature 내부 직접 참조를 피하고, 기능 조합은 페이지 또는 합의된 공개 인터페이스에서 수행한다.
- UI는 표현과 이벤트, Hook은 필요한 상태 흐름, API 모듈은 요청·DTO 검증, 공통 client는 인증·HTTP 오류·취소를 담당한다. 공유 필요성이나 독립 책임이 있는 코드만 분리하며 형식적인 SOLID·추상화·줄 수 제한은 피한다.
- TypeScript strict 유지. `any`, 근거 없는 `as`, non-null assertion, `@ts-ignore`, ESLint 억제 주석으로 오류를 숨기지 않는다. 불가피한 예외는 최소 범위와 이유를 기록한다.
- 외부 응답은 신뢰 경계에서 `unknown`으로 받아 타입 가드 등으로 검증한다. DTO와 화면 모델이 다르면 명시적으로 변환한다.
- 컴포넌트·타입은 PascalCase, 함수·변수는 camelCase, Hook은 `use` 접두사. 의미 있는 이름, 단순한 제어 흐름, 읽기 쉬운 JSX를 사용하고 주석은 정책·산식·예외의 이유를 설명한다.

## 3. React와 상태 관리

- 함수 컴포넌트를 사용한다. 렌더와 상태 updater는 순수하게 유지하고 Props/State를 직접 변경하지 않는다. 이전 상태 기반 갱신에는 함수형 updater를 고려한다.
- 일반 Hook은 최상위에서 호출한다. Effect는 외부 동기화에만 사용하고 파생값은 렌더에서, 사용자 동작은 이벤트 핸들러에서 처리한다. 의존성을 누락하지 않으며 타이머·구독·리스너·요청을 정리한다. Strict Mode를 끄지 않는다.
- 목록 key는 안정적인 고유 ID를 사용한다. 재정렬·삭제되는 목록의 배열 인덱스나 임의 난수를 key로 사용하지 않는다.
- 입력·모달은 로컬 상태, 공유 UI는 필요한 공통 부모/기존 store, 서버 데이터는 기존 조회 계층에 둔다. 공유·복원이 필요한 검색·필터·페이지 조건은 URL 상태로 관리하고 허용값·범위를 검증한다. 파생값과 서버 캐시를 다른 상태에 복제하지 않는다.
- memo/useMemo/useCallback, 가상화, debounce, code splitting은 측정한 비용이나 참조 안정성 필요에 따라 적용한다. 메모이제이션에 정확성을 의존하지 않는다.

## 4. API 공통 규칙

- API 경로·메서드·필드·null·enum·페이지네이션·오류 형식은 서버 계약을 따른다. 공통 client로 인증·헤더·오류를 처리한다.
- 캐시 키에 client/namespace, 회차, 모든 조회 조건 및 필요한 사용자·워크스페이스 범위를 반영한다. 계정 변경 시 요청·캐시·구독을 격리/정리한다. 브라우저 히스토리에는 조회 조건·복귀 위치를 보관하고 서버 응답 전체나 민감 데이터를 저장하지 않는다.
- 요청 취소(AbortSignal)와 최신 요청 식별 검사를 함께 사용해 오래된 응답을 폐기한다. 필터 변경 시 커서·관련 상태를 초기화하고 동일 조건 재선택으로 중복 요청하지 않는다.
- polling·staleTime·focus refetch·retry는 갱신 주기, 서버 비용, 오류 특성에 맞춘다. 무한 재시도 및 비멱등 변경 요청의 자동 재시도 금지. 변경 중 중복 제출을 방지하고 성공·실패·결과 불명을 구분한다. 성공 후 영향받는 캐시만 갱신/무효화하고 낙관적 갱신은 롤백·동시성 정책이 확보된 경우만 사용한다.
- RFC 9457 Problem Details의 `code`와 503 `reasonCode`로 분기한다. 401 인증, 403 권한/정책, 402 CREDIT_INSUFFICIENT 충전 안내, 409 세부 코드, 412 EDIT_CONFLICT, 429 Retry-After, 503 장애/제한적 재조회, 네트워크 실패 및 204 빈 본문을 구분한다. 오류를 정상 빈 결과로 바꾸지 않는다.
- 공개 GET은 no-cache/ETag(회차·정책 버전) 재검증을 우회하지 않는다. 개인·Studio·결제·SSE·운영 API는 no-store이며 지속 저장/Service Worker 캐시를 금지한다. 권한 데이터·금액·회원·편집 데이터는 명시적 검증 없이 캐시하지 않는다.

## 5. UI/UX와 접근성

- 단일 CSS 진입점 `src/shared/styles/index.css`, layer 순서 `base → layout → components → features → accessibility`를 유지한다. 토큰은 tokens.css, 공통 UI 스타일은 shared/ui/styles, 화면 전용 스타일은 feature/styles에서 관리한다. `!important`, ID 선택자, 동일 조건·선택자 중복, 불필요한 특이성, 별도 override/레거시 호환층을 금지한다.
- Button variant/size, FormControl, Modal, 공통 조회/커서 UI, WorkspaceHeading/WorkspaceShell, `signal-title`과 공통 표현 primitive를 재사용한다. feature에서 공통 버튼·필드 색상이나 별도 작업실 폭·제목·사이드 메뉴를 재정의하지 않는다. 표현 컴포넌트에 API 책임을 넣지 않는다.
- 브랜드 원시 → 의미 → 컴포넌트 토큰 관계를 유지하고 신규 스타일은 의미 토큰을 사용한다. Heritage Navy #1E1C33, Studio Blue #3A4FC0, Clear Blue #3478C9(그래프), primary #2D6FB8, Powder Blue #E2EBF8, Apricot #F2A65A(신규) 유지. 위험 액션은 별도 의미 토큰을 사용한다. 호환 원시값을 새 브랜드색으로 해석하거나 기존 값을 강제로 통일하지 않는다.
- 카드·표·검색·사이드바·제목·본문 기준선, 숫자/단위 및 같은 정보의 열/행 위치를 일관되게 유지한다. 필터·탭은 조회 영역 밖에 두고 로딩·빈 결과·긴 제목·큰 숫자에 의한 불필요한 위치 변화를 방지한다. 상세 복귀는 최초 진입 목록과 조회 조건을 보존하며 브라우저 뒤로 가기와 구분한다.
- 초기 로딩·재조회·정상·빈 결과·오류·부분 실패·지연·정책 제한을 구분한다. 조건 변경 즉시 이전 조건의 데이터·오류·추가 페이지 상태를 숨기되 조작 영역과 결과 공간을 유지한다. 함께 해석하는 패널은 같은 회차에서 병렬 조회 후 일관되게 표시한다. 정적 로딩 UI를 사용하고 인위적 지연·장식 애니메이션·불필요한 재마운트를 금지한다.
- 핵심 정보 우선, 불필요한 카드·그래프·그라데이션·장식 금지. 그래프는 실제 데이터·기간·단위·분모·라벨을 사용한다. Studio 저장 상태는 상단 행동 그룹에 텍스트로 표시하고, 모니터링 0/미조회/제한 및 연결 상태/알림 설정을 구분한다. 콘텐츠 추이와 전망 변화, 크레딧 지급 대비 사용량과 잔액·예약을 혼동하지 않는다. 안내 문구는 관련 탭에만 표시한다.
- WCAG 2.2 AA를 목표로 시맨틱 요소, label, 키보드(차트 포함), focus 표시/복원, 대체 텍스트, 대비, 확대, reduced-motion, 오류 안내를 검증한다. 색상만으로 상태를 전달하지 않는다.
- 390/768/820/1024/1180/1440px 대표 너비에서 긴 한글·영문, 후보 3개, 큰 수치, 미수집·오류·제한, overflow와 모바일 메뉴·표 스크롤을 확인한다. 전역 overflow-x:hidden으로 결함을 숨기지 않는다.

## 6. LUFILT 도메인 계약

아래 계약은 일반 관례보다 우선한다. 관련 변경의 회귀 검증은 CODE_REVIEW.md §4를 따른다.

### 6.1 트렌드 · 회차 · 공개 정책

- KST 00/15/30/45분이 `roundAt`, `cutoffAt = roundAt + 5분`, 공개 시각은 `publishedAt`. GET /trends/current를 1분마다 조회한다. 정각에 새 회차가 반영된 것으로 가정하지 않는다. 지연은 현재 시각과 roundAt으로 계산하며 t+10분(p95)은 목표이다.
- 목록 RoundMeta/items/summary는 동일 회차를 유지하고 상세 GET /topics/{topicId} 및 급상승에 목록 roundAt을 전달한다. 새 회차는 목록 단위로 교체하고 부분 덮어쓰지 않는다. 추이/근거 API에 미정 roundAt을 추가하거나 회차 고정이라고 표시하지 않는다.
- nextCursor는 불투명 문자열이다. 모든 조건(기간·정렬·카테고리·상태·검색·discovery) 변경 시 초기화하고 이어 읽기는 기존 회차를 사용한다. 400 CURSOR_MISMATCH는 커서를 폐기하고 첫 페이지 재조회, 410 SNAPSHOT_EXPIRED(2일)는 현재 회차 재조회 안내. 서버 summary를 현재 페이지 항목으로 재계산하지 않는다.
- 목록 기간 1d/7d(기본 7d), limit 기본 20/최대 50. 급상승 기본 5/최대 20. /topics/search q 1~50자, limit 기본 10/최대 20. 정렬은 계약 enum, UUID는 문자열, category는 YouTube ID 문자열 또는 OTHER(화면명 상수 매핑). 시각은 ISO 8601 +09:00, 날짜는 KST YYYY-MM-DD.
- platformStatus(OK/DELAYED/DISABLED), degraded, transitionsHeld, restricted를 구분한다. 200 degraded는 마지막 정상 회차·경과 시간 표시, 30일 추이/근거/전망 등 일부 503은 해당 영역만 오류 처리. 보류를 상승·하락으로 추론하지 않는다.
- 점수·순위·전망·상태·급상승은 서버 결과를 사용한다. surgeRatio(2 이상)는 소수 1자리 배수로 표시하며 rank/surgeScore 순서를 유지한다. 비율로 재정렬하지 않는다. null(미수집/비교 불가/제한 등)과 실제 0을 구분하고 차트에서 null을 0으로 연결하지 않는다. NAVER ratio는 기간 내 상대값이므로 주제 간 절대 비교 금지.
- 301 병합의 최종 주제·URL과 410 TOPIC_REMOVED를 구분하고 Fetch 리다이렉트 실제 동작을 검증한다. 비교는 최대 3개이며 기존 목록·추이 API를 조합한다.
- 정책 플래그 기본 off(개발 예외). restricted/403 SOURCE_RESTRICTED 시 지표·기능(급상승·광고 집계·판정 포함)과 이전 캐시·내보내기 데이터를 제거하고 허용 근거 링크만 표시한다. 정책 감지·캐시 제거 시점을 검증하고 새 정책 API/SSE를 가정하지 않는다. 금지 데이터 복구·파생 점수 계산·외부 LLM 직접 호출 금지. 근거 광고 A/N/U 및 기간은 서버 응답 그대로 사용한다.

### 6.2 인증 · 워크스페이스 · 보안

- /api/v1 REST/SSE는 Bearer. Access Token 메모리(15분), Refresh Token 서버 HttpOnly/Secure/SameSite=Strict 쿠키(14일). 토큰·비밀번호·개인정보·결제·LLM 민감 정보는 브라우저 저장소·URL·번들·로그·분석 이벤트에 남기지 않는다. 프론트 환경 변수도 공개될 수 있다고 가정한다.
- 쿠키는 필요한 인증 요청에만 credentials 사용. 허용 Origin은 웹 도메인 하나, credentials는 /auth 경로만 허용하며 refresh/logout Origin 검증을 우회하지 않는다. 401 TOKEN_EXPIRED는 공통 갱신, 동시 요청은 가능하면 단일 갱신, 원 요청 복구 횟수 제한. 로그아웃·차단·갱신 실패 시 세션·개인 캐시 정리, 늦은 응답으로 세션 복구 금지.
- /auth/signup, /auth/login 사용. 가입 확인/재설정 fragment 토큰은 메모리에 보관하고 명시적 확인에서만 /auth/signup/verify 또는 /auth/password-reset/confirm 호출. Google /auth/done은 /auth/refresh 사용. 회원 이름 1~30자, PATCH /me 응답 확인 후 반영.
- X-Workspace-Id(없으면 개인 공간)를 전달한다. 권한 없음과 미존재는 공통 404이며 타 공간의 존재를 추론하지 않는다. 프론트 가드는 UX 수단이고 최종 인가·가격·검증은 서버 책임이다.
- 신뢰할 수 없는 HTML 삽입 금지. HTML이 필수면 검증된 sanitizer·URL 정책 적용. 외부 링크·이미지·리다이렉트 목적지를 검증한다. 비밀 키·DB 정보·서버 토큰을 프론트에 넣지 않고 테스트에 실제 고객 데이터를 사용하지 않는다.

### 6.3 SSE · 알림 · 모니터링

- fetch + ReadableStream 공통 모듈(Authorization 및 POST 필요)을 사용한다. EventSource로 교체하지 않는다. HTTP 상태·Content-Type 확인, UTF-8/이벤트 경계 분할·복수 data·25초 heartbeat·알 수 없는 이벤트·payload 검증·cleanup 처리. 수신 활동으로 유휴 연결 판단, 실패 시 제한적 백오프.
- 알림 SSE는 App 수준 한 연결. GET /notifications/stream의 id(회차 epoch 초-회차 순번)를 Last-Event-ID로 유지하고 notificationId로 중복 제거, 계정별 격리. reset(30일 보관 초과)은 /notifications 첫 페이지 조회, TOKEN_EXPIRED는 갱신 후 같은 커서 재연결. 로그아웃/언마운트 시 종료. SSE로 현재 회차 1분 조회를 대체하지 않는다.
- 새 알림/reset/읽음 성공 후 알림함 갱신. unreadCount/readAt은 서버 기준. 화면 알림 설정만 브라우저에 저장하고 메일은 관심 주제별 alertMode를 따른다. 동일 관심 주제의 상태 변화와 급상승은 서버에서 합쳐 6시간당 한 번 제한하며 프론트 하루 필터를 추가하지 않는다. 일괄 변경은 updated/failed를 분리하고 실패 항목만 재시도한다.

### 6.4 Studio · 생성 · 프로젝트

- POST /ai/content-ideas(후보 3개)와 /ai/scripts(선택 후보 1개) 분리. reserved→candidate→done/error, reserved→delta→done/error를 구분하고 후보 번호/requestId로 관리한다. delta는 임시 표시이며 저장된 결과로 간주하지 않는다.
- RESERVED/STREAMING/SUCCEEDED/FAILED/CANCELLED/EXPIRED는 서버 상태를 따른다. 연결 종료·화면 이동·Abort는 구독 중단일 뿐 취소가 아니다. 취소는 POST /ai/requests/{requestId}/cancel, 결과/202 복구는 GET /ai/requests/{requestId}. 완료·취소 경합은 서버 상태로 결정한다.
- 생성 ID 미수신 시 다른 기록으로 접수를 추정하지 않는다. 사용자 재확인 후 동일 키·본문으로 복구하고 보류 명령은 같은 세션 메모리에만 유지한다. 단순 재연결을 새 생성 POST로 처리하지 않는다.
- 사용자 동작별 UUID Idempotency-Key(생성·과금·프로젝트 생성). 같은 동작 복구는 같은 키·본문, 수정/재생성은 새 키. 409 IDEMPOTENCY_CONFLICT 자동 우회 금지. 서버가 키를 저장하지 않은 402/429 거절은 같은 동작 재시도 가능.
- 서버 featurePrices 및 /billing/wallet 확인 후 생성 활성화. 진행 중 추가 생성 방지. chargedCredits와 서버 가격을 기준으로 부분 성공·취소·실패의 결과 수/차감을 표시하고 지갑 재조회. 초기 설계값(후보 예약 2: 0개=0, 1~2개=1, 3개=2; 대본 예약 3: 0개=0, 1개=3)은 참고이며 과금 하드코딩 금지.
- 프로젝트 format/topicId 불변. 유형 변경은 같은 주제로 새 프로젝트 생성. 삭제 재확인. draft는 64KB 이하 전체 JSON 교체(PATCH), 필드·채널 길이는 계약 준수. 응답 ETag/버전을 보존·검증하고 PATCH·현재 초안 버전 저장·apply·restore에 If-Match 사용. 412는 사용자 초안 보존 및 최신 GET/비교, 자동 덮어쓰기 금지. 별도 초안 보관은 POST /projects/{projectId}/versions에 draft 명시, If-Match 없음.
- 신규 대본 성공은 기존 초안 저장 후 If-Match로 적용(스크립트 적용에 후보 번호 전송 금지). 충돌·과거 복구 결과는 명시적 적용. 완료된 후보/대본만 적용하고 서버 ETag·draft·source/basis를 사용한다.
- LLM 출력은 HTML/링크 해석 없이 텍스트로 렌더링. Markdown 내보내기는 현재 초안/프로젝트와 조회한 참고 자료 조합(전용 API 없음, 서버 변경 없음). 세션 변경 응답 및 시연 링크·제한/만료 메타데이터·비허용 URL 제외, 최신 정책 재확인.

### 6.5 참고 자료 · 영상

- HTTPS/허용 호스트와 platform/externalId 검증, YouTube ID와 원본 URL 일치 확인 후 iframe 구성. 임의 URL을 서버에 보내지 않는다. 삽입 재생 오류를 처리하며 만료·제한 자료의 메타데이터를 재생성/노출하지 않는다. 만료는 허용 원본 링크만 표시, 정책 제한 시 재생·저장·신고 차단.
- 저장은 200/201 및 대상 일치, 해제 204, 신고 202(접수일 뿐 복구 성공 아님). 404/403/429 오류를 구분한다. 시연 합성 영상은 외부 썸네일·플레이어·원본 링크 및 실제 변경 요청 차단.

### 6.6 결제 · 크레딧 · 탈퇴

- 잔액·예약·사용 가능량 및 지급/만료/원장을 서버 기준으로 표시한다. 로컬 차감·지급·환불액을 확정하지 않는다. 상품 []는 판매 전 상태, 결제 미리보기는 실제 PG와 분리한다.
- 주문 생성은 productId만 보내고 checkout amountKrw/clientKey 등 서버값을 사용한다. 주문 생성·승인·환불은 동작별 Idempotency-Key 적용. PG 성공 콜백 뒤 /billing/orders/{orderId}/confirm에 paymentKey 전송, 서버 PAID 확인 후 성공 표시. APPROVING/UNKNOWN은 확인 중, REVIEW는 확인 필요. 응답 유실은 동일 승인 키/호출 및 GET 주문으로 복구. REFUNDED/PARTIALLY_REFUNDED를 PAID로 표시하지 않는다.
- 환불에 임의 금액 전송 금지. UNKNOWN/202는 결과 미확정, 실제 주문 조회 계약으로 확인(미정 환불 GET 금지). 409 REFUND_NOT_AVAILABLE/ORDER_NOT_APPROVABLE 구분. 결제·환불·생성 정산 후 지갑·주문·원장 재조회.
- 탈퇴 전 GET /billing/orders의 모든 커서 페이지에서 refundable 확인·안내 후 사용자 명시 확인으로 DELETE /me. 409 BILLING_IN_PROGRESS 안내 및 재조회, 204 확인 후 세션·개인 화면 정리. 자동 삭제 재시도 금지.

### 6.7 대시보드 · 시연 · 배포

- 대시보드는 /watchlist(limit=5), /watchlist/history(period=7d, limit=4), /projects(status=IN_PROGRESS,REVIEW, limit=4), /references(limit=4)를 조합하고 영역별 오류를 처리한다. 미정 전용 API를 만들지 않는다.
- 시연/운영은 App 및 feature UI와 DTO·Hook·오류 처리를 공유한다. src/dev transport는 앱 진입점 DEV 조건으로만 로드하고 운영 feature/shared에서 참조하지 않는다. 시연 전용 UI/라우터/재귀 HTML 렌더러 금지. 운영 장애를 합성 데이터로 대체하지 않는다. 합성 데이터는 로컬/CI에서만 시연으로 표시하며 인스턴스별 격리, 실제 이메일·결제·생성·취소·저장·읽음·탈퇴·SSE 등 외부/변경 요청 금지. 입력 시연과 실제 저장을 구분한다.
- S3/CloudFront는 정적 파일만 배포하고 API/SSE는 API Origin 직접 연결. CDN API 캐시·인프라 임의 변경 금지. SPA 새로고침·자산 경로·Origin/CORS를 실제 배포에서 확인한다. 운영 API는 내부 SSH 터널·TOTP 운영 토큰(15분) 전용이며 공개 라우트/브라우저 호출 금지.

## 7. 검증 및 완료 조건

- 기존 도구를 사용하여 정상·실패·경계·동시성 테스트를 작성한다. 순수 함수는 단위, API/화면은 통합, 주요 여정은 E2E로 사용자 동작과 계약을 검증한다. 기존 assertion을 약화하거나 테스트를 삭제하여 통과시키지 않는다. 성능 주장은 요청 수·Profiler·브라우저 측정 결과로 뒷받침한다.
- lockfile과 scripts를 확인하고 안전한 개발/CI 환경에서 실행한다. Phase 56 기준 `npm run verify`는 lint → test → build이며 build에 CSS·타입 검사가 포함된다. E2E는 실제 스크립트와 환경이 있는 경우만 실행한다.

```bash
npm run lint          # ESLint
npm run check:styles  # CSS 구조와 토큰
npm run typecheck     # TypeScript 전체 타입
npm test              # 단발 Vitest
npm run build         # CSS + 타입 + Vite 운영 빌드
```

- UI 변경은 실제 렌더/캡처, 대표 너비, 관련 탭·모달·오류 상태를 확인한다. 합성 API·모의 히스토리·대체 런타임 검사는 정식 빌드·실서버·실제 브라우저 검증과 구분한다. 픽셀 일치나 운영 품질을 추정하지 않는다.
- 최종 보고는 변경 목적, 핵심 파일, 선택 이유, 명령별 실제 결과, 기존 결함과 신규 회귀, 남은 위험·미검증 사유를 포함한다. P0/P1과 필수 검사 실패를 해결하기 전 병합을 권하지 않는다. 정식 타입·테스트·빌드·실서버 통합 검증 전 운영 배포를 승인하지 않는다.
