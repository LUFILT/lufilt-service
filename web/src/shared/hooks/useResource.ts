import { useCallback, useEffect, useState } from 'react';
import { describeError, retryAt } from '../api/errors';
import { fetchQuery, evictQuery, type QueryCachePolicy } from './queryCache';
import type { ResourceState } from './resourceState';
export type { ResourceState } from './resourceState';

type Loader<T> = (signal: AbortSignal) => Promise<T>;
interface Request<T> { key: string; load: Loader<T>; enabled: boolean; cache?: QueryCachePolicy }
interface Entry<T> { request: Request<T>; value: ResourceState<T> }
const pending = <T,>(request: Request<T>): Entry<T> => ({ request, value: { status: 'loading' } });
const errorState = (error: unknown): ResourceState<never> => ({ status: 'error', error: describeError(error), retryAt: retryAt(error) });

export function useResource<T>(key: string, load: Loader<T>, enabled = true, cache?: QueryCachePolicy): ResourceState<T> & { retry: () => void; fail: (error: unknown) => void } {
    const [entry, setEntry] = useState<Entry<T>>(() => pending({ key, load, enabled, cache }));
    const changed = entry.request.key !== key || entry.request.load !== load || entry.request.enabled !== enabled ||
        entry.request.cache?.owner !== cache?.owner || entry.request.cache?.namespace !== cache?.namespace ||
        entry.request.cache?.maxAgeMs !== cache?.maxAgeMs;
    // 이전 조건의 응답을 숨기되, HTTP 재검증을 메모리 캐시로 건너뛰지 않는다.
    const current = changed ? pending({ key, load, enabled, cache }) : entry;
    if (changed) setEntry(current);
    const { request } = current;
    const status = current.value.status;
    useEffect(() => {
        if (!request.enabled || status !== 'loading') return;
        const controller = new AbortController();
        const publish = (value: ResourceState<T>) => {
            if (!controller.signal.aborted) setEntry(previous => previous.request === request ? { request, value } : previous);
        };
        void (async () => {
            try {
                const data = await (request.cache ? fetchQuery(request.cache, request.key, request.load, controller.signal) : request.load(controller.signal));
                publish({ status: 'success', data });
            } catch (error) { publish(errorState(error)); }
        })();
        return () => controller.abort();
    }, [request, status]);
    const retry = useCallback(() => {
        if (!request.enabled || (current.value.retryAt ?? 0) > Date.now()) return;
        if (request.cache) evictQuery(request.cache, request.key);
        setEntry(previous => previous.request === request ? pending({ ...request }) : previous);
    }, [request, current.value.retryAt]);
    const fail = useCallback((error: unknown) => {
        if (request.cache) evictQuery(request.cache, request.key);
        // 정책 오류에서는 이미 조회한 데이터까지 폐기하고 진행 중 요청을 취소한다.
        setEntry(previous => previous.request === request ? { request: { ...request }, value: errorState(error) } : previous);
    }, [request]);
    return { ...current.value, retry, fail };
}
