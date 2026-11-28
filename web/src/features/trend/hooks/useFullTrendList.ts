import { useCallback, useEffect, useRef, useState } from 'react';
import { ApiError, type ApiClient } from '../../../shared/api/client';
import { cursorNotice, cursorRecovery } from '../../../shared/api/cursorRecovery';
import { describeError, retryAt } from '../../../shared/api/errors';
import { useResource } from '../../../shared/hooks/useResource';
import { mergeCursorItems } from '../../../shared/hooks/useCursorResource';
import { trends, type Filters, type Trends, type RoundMeta } from '../api';
import type { RoundSnapshot } from '../TrendPage';

interface ListHistory { key: string; scrollY: number }
export const listHistoryKey = (f: Filters) => JSON.stringify([f.q, f.category, f.period, f.sort, f.state, !!f.discovery]);
const policyKey = (m: RoundMeta) => JSON.stringify([m.restricted, Object.entries(m.platformStatus).sort(([a],[b]) => a.localeCompare(b))]);
const samePolicy = (a: RoundMeta, b: RoundMeta) => policyKey(a) === policyKey(b);

/** 히스토리에는 조회 조건과 위치만 저장한다. 서버 결과는 재진입 시 HTTP로 검증한다. */
function restoreScroll(key: string): number | undefined {
    const saved: unknown = history.state?.lufiltTrendList;
    if (!saved || typeof saved !== 'object' || !('key' in saved) || saved.key !== key || !('scrollY' in saved)) return undefined;
    return typeof saved.scrollY === 'number' && Number.isFinite(saved.scrollY) && saved.scrollY >= 0 ? saved.scrollY : undefined;
}
export function useFullTrendList(client: ApiClient, filters: Filters, latest: RoundSnapshot | null, onRefresh?: () => void) {
    const key = listHistoryKey(filters);
    const policy = latest ? policyKey(latest.meta) : '';
    const [stored, setStored] = useState<{ key: string; data: Trends } | null>(null);
    const existing = stored?.key === key && latest && samePolicy(stored.data, latest.meta) ? stored : null;
    useEffect(() => { if (stored && !existing) setStored(null); }, [stored, existing]);
    const target = existing?.data.roundAt ?? latest?.meta.roundAt;
    const { q, category, period, sort, state, discovery } = filters;
    const load = useCallback((signal: AbortSignal) => {
        if (!target) throw new Error('공개 회차가 없습니다.');
        return trends(client, { q, category, period, sort, state, discovery }, target, signal);
    }, [client, q, category, period, sort, state, discovery, target]);
    const source = useResource(JSON.stringify([key, target, policy]), load, !!latest);
    const data = latest ? (existing?.data ?? source.data) : undefined;
    const [failure, setFailure] = useState<{ key: string; message: string; until: number } | null>(null);
    const [notice, setNotice] = useState<{ key: string; message: string } | null>(null);
    const [busy, setBusy] = useState(false);
    const pending = useRef<AbortController | null>(null);
    const requestKey = JSON.stringify([key, target, policy]);
    useEffect(() => {
        setBusy(false); setFailure(null);
        return () => { pending.current?.abort(); pending.current = null; };
    }, [requestKey]);
    const reset = () => {
        pending.current?.abort(); pending.current = null;
        setBusy(false); setFailure(null); setStored(null);
        source.retry();
    };
    const retry = () => { setNotice(null); reset(); };
    const more = async () => {
        if (!data?.nextCursor || pending.current || (failure?.key === key && failure.until > Date.now())) return;
        const controller = new AbortController();
        pending.current = controller;
        setBusy(true); setFailure(null); setNotice(null);
        // 커서가 가리키는 기존 회차를 끝까지 유지한다.
        setStored({ key, data });
        try {
            const next = await trends(client, filters, data.roundAt, controller.signal, data.nextCursor);
            if (controller.signal.aborted || pending.current !== controller) return;
            if (next.restricted && !data.restricted) throw new ApiError(403, 'SOURCE_RESTRICTED', '공개 제한');
            if (next.roundAt !== data.roundAt || !samePolicy(next, data) || next.nextCursor === data.nextCursor) {
                throw new ApiError(400, 'CURSOR_MISMATCH', '회차 또는 커서 불일치');
            }
            setStored({ key, data: { ...data, items: mergeCursorItems(data.items, next.items, item => item.topicId), nextCursor: next.nextCursor } });
        } catch (error) {
            if (controller.signal.aborted || pending.current !== controller) return;
            const action = cursorRecovery(error);
            if (action === 'restricted') { setStored(null); source.fail(error); onRefresh?.(); }
            else if (action === 'restart' || action === 'latest') {
                setNotice({ key, message: cursorNotice(action) });
                reset();
                if (action === 'latest') onRefresh?.();
            } else setFailure({ key, message: describeError(error), until: retryAt(error) });
        } finally {
            if (pending.current === controller) { pending.current = null; setBusy(false); }
        }
    };
    const save = () => {
        if (!data) return;
        const saved: ListHistory = { key, scrollY: window.scrollY };
        try { history.replaceState({ ...history.state, lufiltTrendList: saved }, ''); } catch { /* 기록 실패가 상세 이동을 막지 않는다. */ }
    };
    return { data, loading: !data && source.status === 'loading', error: data ? undefined : source.error, retryAt: source.retryAt, retry, more, busy, failure: failure?.key === key ? failure : null, notice: notice?.key === key ? notice.message : undefined, save, restoreY: restoreScroll(key) };
}
