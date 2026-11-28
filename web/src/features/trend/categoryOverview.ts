import { categories, trends, type Filters, type RoundMeta, type Trends } from './api';
import type { ApiClient } from '../../shared/api/client';

export const CATEGORY_PREVIEW_LIMIT = 3;
export const isCategoryOverview = (filters: Filters) => !filters.category && !filters.q.trim();

/** 전체 목록 첫 페이지를 잘라 쓰면 뒤쪽 분야가 누락되므로 분야별 순위를 서버에서 조회한다. */
export async function loadRanking(client: ApiClient, filters: Filters, meta: RoundMeta, signal: AbortSignal, navIds: readonly string[] = Object.keys(categories)): Promise<Trends> {
    const first = await trends(client, filters, meta.roundAt, signal);
    if (first.roundAt !== meta.roundAt) throw new Error('회차 불일치');
    if (!isCategoryOverview(filters) || first.restricted || meta.restricted) return first;

    const items: Trends['items'] = [];
    const keys = navIds;
    // 한 번에 최대 네 분야만 요청해 초기 조회의 동시 부하를 제한한다.
    for (let offset = 0; offset < keys.length; offset += 4) {
        signal.throwIfAborted();
        const batch = await Promise.all(keys.slice(offset, offset + 4).map(async category => {
            const result = await trends(client, { ...filters, category }, meta.roundAt, signal, undefined, CATEGORY_PREVIEW_LIMIT);
            if (result.roundAt !== first.roundAt || result.restricted !== first.restricted ||
                JSON.stringify(result.platformStatus) !== JSON.stringify(first.platformStatus)) {
                throw new Error('분야별 조회 조건이 변경되었습니다. 다시 조회해 주세요.');
            }
            if (result.items.some(item => item.category !== category)) throw new Error('분야별 조회 결과 불일치');
            return result.items.slice(0, CATEGORY_PREVIEW_LIMIT);
        }));
        items.push(...batch.flat());
    }
    // 전체 집계는 서버 전체 조회값을 사용한다. 분야별 미리보기는 페이지네이션하지 않는다.
    return { ...first, items, nextCursor: null };
}
