import type {Page} from './routes';

export type DetailOrigin = {page: Page; depth: number};
const origins: readonly Page[] = ['discover', 'categories', 'trend-list', 'monitor', 'dashboard', 'projects', 'studio', 'credits', 'account', 'pricing', 'terms', 'privacy'];

export function readDetailOrigin(state: unknown): DetailOrigin | null {
    if (!state || typeof state !== 'object') return null;
    if ('detailOrigin' in state) {
        const value = state.detailOrigin;
        if (value && typeof value === 'object' && 'page' in value && 'depth' in value) {
            const page = origins.find(candidate => candidate === value.page);
            if (page && typeof value.depth === 'number' && Number.isSafeInteger(value.depth) && value.depth > 0) return {page, depth: value.depth};
        }
    }
    // Phase 47에서 생성된 브라우저 히스토리도 기존 목록으로 복귀한다.
    if ('trendListDepth' in state && typeof state.trendListDepth === 'number' && Number.isSafeInteger(state.trendListDepth) && state.trendListDepth > 0) return {page:'trend-list',depth:state.trendListDepth};
    if ('fromTrendList' in state && state.fromTrendList === true) return {page:'trend-list',depth:1};
    return null;
}

export function nextDetailOrigin(from: Page, state: unknown, replace: boolean): DetailOrigin | null {
    if (from === 'detail') {
        const origin = readDetailOrigin(state);
        return origin ? {...origin,depth:origin.depth + (replace ? 0 : 1)} : null;
    }
    return !replace && origins.includes(from) ? {page:from,depth:1} : null;
}

export function detailBackLabel(origin: DetailOrigin | null): string {
    switch (origin?.page) {
        case 'monitor': return '모니터링';
        case 'dashboard': return '내 작업실';
        case 'discover': case undefined: return '트렌드 탐색';
        default: return '이전 화면';
    }
}
