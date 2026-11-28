import { ApiError } from './client';

export type CursorRecovery = 'restart' | 'latest' | 'restricted' | 'retry';

/** 커서 오류는 동일한 커서로 자동 재시도하지 않는다. */
export function cursorRecovery(error: unknown): CursorRecovery {
    if (!(error instanceof ApiError)) return 'retry';
    if (error.status === 400 && error.code === 'CURSOR_MISMATCH') return 'restart';
    if (error.status === 410 && error.code === 'SNAPSHOT_EXPIRED') return 'latest';
    if (error.status === 403 && error.code === 'SOURCE_RESTRICTED') return 'restricted';
    return 'retry';
}

export function cursorNotice(action: 'restart' | 'latest'): string {
    return action === 'latest'
        ? '이전 회차의 보관 기간이 지나 현재 회차부터 다시 조회합니다.'
        : '조회 조건이 변경되어 첫 페이지부터 다시 조회합니다.';
}
