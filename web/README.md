<div align="center">
  <h1>Lufilt</h1>
  <p><strong>수많은 데이터에서 가치 있는 신호를 선별하다.</strong></p>
  <p>트렌드 인텔리전스 · 콘텐츠 기획 플랫폼</p>
  <p>
    <img src="https://img.shields.io/badge/React-18.3.1-1E1C33?style=flat-square&logo=react&logoColor=61DAFB" alt="React 18.3.1" />
    <img src="https://img.shields.io/badge/TypeScript-5.8.3-3178C6?style=flat-square&logo=typescript&logoColor=white" alt="TypeScript 5.8.3" />
    <img src="https://img.shields.io/badge/Vite-8.4.0-3A4FC0?style=flat-square&logo=vite&logoColor=white" alt="Vite 8.4.0" />
    <img src="https://img.shields.io/badge/Node.js-26.13.1-1E1C33?style=flat-square&logo=nodedotjs&logoColor=white" alt="Node.js 26.13.1" />
  </p>
  <p>
    <a href="#주요-기능">주요 기능</a> ·
    <a href="#시작하기">시작하기</a> ·
    <a href="#프로젝트-구조">프로젝트 구조</a> ·
    <a href="#코드-품질">코드 품질</a>
  </p>
</div>

---

## 프로젝트 소개

LUFILT(루필트)는 다양한 콘텐츠와 관심도 데이터를 기반으로 트렌드를 탐색하고, 그 근거를 콘텐츠 기획으로 연결하는 서비스입니다.

트렌드의 변화와 상승 전망을 확인하고, 관심 키워드를 모니터링하며, Studio에서 콘텐츠 전략과 대본을 기획할 수 있습니다. 이 저장소는 LUFILT의 React 프론트엔드입니다.

## 주요 기능

| 기능 | 설명 |
| :--- | :--- |
| **트렌드 탐색** | 실시간 급상승, 신규 발견, 7일 상승 전망 및 분야별 순위 |
| **트렌드 분석** | 키워드 비교, 콘텐츠 추이, 관련 영상 및 분석 근거 |
| **모니터링** | 관심 키워드 관리, 상태 변화 기록 및 실시간 알림 |
| **Studio** | 콘텐츠 전략 후보 생성, 대본 작성, 기획 참고 자료 관리 |
| **작업실** | 대시보드, 프로젝트·버전 관리, 크레딧 및 계정 설정 |

## 기술 스택

| 구분 | 기술 |
| :--- | :--- |
| Frontend | React 18.3.1 · TypeScript 5.8.3 (strict) |
| Build | Vite 8.4.0 · Node.js 26.13.1 · npm 11.20.0 |
| Styling | CSS Cascade Layers · Design Tokens |
| Communication | REST API · Fetch SSE |
| Quality | ESLint · Vitest · CSS 구조 검사 |
| Deployment (설계) | AWS S3 · CloudFront / Spring Boot 4 API 직접 연결 |

## 시작하기

### 1. 개발 환경 준비

개발 환경 기준은 Node.js 26.13.1, npm 11.20.0입니다. Node.js는 공식 설치 프로그램으로 설치합니다. 의존성의 실제 버전은 `package.json`과 `package-lock.json`을 기준으로 관리합니다.

```bash
# lockfile 기준 의존성 설치
npm ci

# 개발 서버 실행
npm run dev
```

개발 환경에서는 기본적으로 합성 API를 사용하는 시연 모드가 실행됩니다. 합성 데이터를 통해 주요 화면과 사용자 흐름을 확인할 수 있습니다. 시연 모드는 읽기 전용입니다.

최초 설치로 lockfile을 생성할 때는 `npm install`을 사용합니다. `package-lock.json`은 Git에서 관리합니다.

### 2. 실제 API 연결

`.env.example`을 `.env.local`로 복사하고 아래 값을 설정합니다.

```dotenv
VITE_MODE=live
VITE_API_ORIGIN=https://api.example.invalid
```

`VITE_API_ORIGIN`은 실제 API Origin으로 변경해야 합니다. 운영 빌드에는 HTTPS Origin이 필요하며, `VITE_*` 변수는 공개 가능한 설정값 전용입니다. 비밀 키와 서버 토큰은 서버에서 관리합니다.

## 프로젝트 구조

```text
src/
├── app/          # 애플리케이션 초기화 및 환경 연결
├── pages/        # 페이지 구성과 라우팅
├── features/     # 기능별 UI, API, DTO, 상태 및 스타일
│   ├── trend/       # 트렌드 탐색·분석
│   ├── monitor/     # 관심 키워드·모니터링
│   ├── studio/      # 콘텐츠 기획·편집
│   ├── projects/    # 프로젝트·버전 관리
│   ├── references/  # 기획 참고 자료
│   ├── workspace/   # 작업실
│   ├── auth/        # 인증
│   └── billing/     # 크레딧·결제
├── shared/       # 공통 API, Hook, UI, 라우팅, 디자인 토큰
└── dev/          # 개발 전용 합성 API

public/           # 브랜드 및 정적 리소스
tests/            # 단위·회귀 테스트
scripts/          # 스타일 검사
```

기본 의존성 방향은 `app → pages → features → shared`입니다. 기능별 책임을 분리하고 공통 모듈에 특정 기능의 비즈니스 로직이 유입되지 않도록 관리합니다.

## 코드 품질

```bash
# ESLint 및 React Hooks 검사
npm run lint

# TypeScript 전체 타입 검사
npm run typecheck

# 단위·회귀 테스트
npm test

# CSS 구조 검사
npm run check:styles

# 운영 빌드 (CSS 및 타입 검사 포함)
npm run build

# 필수 검증 통합 실행
npm run verify
```

개발 규칙과 리뷰 기준은 다음 문서를 따릅니다.

| 문서 | 내용 |
| :--- | :--- |
| [AGENTS.md](./AGENTS.md) | 개발 원칙, 아키텍처, API 계약 및 UI 규칙 |
| [CODE_REVIEW.md](./CODE_REVIEW.md) | 리뷰 체크리스트, 회귀 검증 및 병합 기준 |

## 개발 현황

트렌드 탐색·분석, 모니터링, Studio 및 작업실의 프론트엔드 기능을 구현했습니다. 실제 API 연동과 운영 배포는 후속 검증 범위입니다.

---

<div align="center">
  <sub>Lufilt · Trend Intelligence & Content Planning</sub>
</div>
<div>
<sub>Designed & Developed by Lucium</sub>
</div>


