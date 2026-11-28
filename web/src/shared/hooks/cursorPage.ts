/** 조회 결과와 페이지 메타데이터의 공통 계약 (React에 의존하지 않는다). */
export interface CursorPage<T, M = unknown> {
    items: T[];
    nextCursor: string | null;
    meta: M;
}
