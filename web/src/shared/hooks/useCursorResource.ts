import { useEffect, useRef, useState } from 'react';
import { ApiError } from '../api/client';
import { cursorNotice, cursorRecovery } from '../api/cursorRecovery';
import { describeError, retryAt } from '../api/errors';
import { useResource } from './useResource';

import type { CursorPage } from './cursorPage';
export type { CursorPage } from './cursorPage';
export function mergeCursorItems<T>(previous: T[], next: T[], identity: (item: T) => string): T[] {
    const seen = new Set(previous.map(identity));
    return [...previous, ...next.filter(item => {
        const id = identity(item);
        if (seen.has(id)) return false;
        seen.add(id);
        return true;
    })];
}
export function useCursorResource<T, M>(key: string, load: (signal: AbortSignal, cursor?: string) => Promise<CursorPage<T, M>>, identity: (v: T) => string, enabled = true, compatible?: (a: M, b: M) => boolean) {
    const first = useResource(key, load, enabled);
    const [merged, setMerged] = useState<{ first: CursorPage<T, M>; value: CursorPage<T, M> } | null>(null);
    const [error, setError] = useState<{ first: CursorPage<T, M>; message: string; until: number } | null>(null);
    const [loadingPage, setLoadingPage] = useState<CursorPage<T, M> | null>(null);
    const [notice, setNotice] = useState<{ key: string; message: string } | null>(null);
    const pending = useRef<AbortController | null>(null);
    useEffect(() => () => { pending.current?.abort(); pending.current = null; }, [key, first.data, enabled]);
    const data = enabled ? (merged && merged.first === first.data ? merged.value : first.data) : undefined;
    const failure = error && error.first === first.data ? error : null;
    const restart = (action: 'restart' | 'latest') => {
        setMerged(null);
        setError(null);
        setNotice({ key, message: cursorNotice(action) });
        first.retry();
    };
    const more = async () => {
        const base = first.data;
        if (!data?.nextCursor || pending.current || !base || (failure && failure.until > Date.now())) return;
        const controller = new AbortController();
        pending.current = controller;
        setLoadingPage(base);
        setError(null);
        setNotice(null);
        try {
            const next = await load(controller.signal, data.nextCursor);
            if (controller.signal.aborted || pending.current !== controller) return;
            if (next.meta && typeof next.meta === 'object' && 'restricted' in next.meta && next.meta.restricted === true && !(data.meta && typeof data.meta === 'object' && 'restricted' in data.meta && data.meta.restricted === true)) {
                setMerged(null); first.fail(new ApiError(403, 'SOURCE_RESTRICTED', '공개 제한')); return;
            }
            if ((compatible && !compatible(data.meta, next.meta)) || next.nextCursor === data.nextCursor) {
                restart('restart');
                return;
            }
            setMerged({ first: base, value: { ...data, items: mergeCursorItems(data.items, next.items, identity), nextCursor: next.nextCursor } });
        } catch (error) {
            if (controller.signal.aborted || pending.current !== controller) return;
            const action = cursorRecovery(error);
            if (action === 'restart' || action === 'latest') restart(action);
            else if (action === 'restricted') {
                setMerged(null);
                first.fail(error);
            } else setError({ first: base, message: describeError(error), until: retryAt(error) });
        } finally {
            if (pending.current === controller) { pending.current = null; setLoadingPage(null); }
        }
    };
    return { ...first, data, busy: !!first.data && loadingPage === first.data, more: () => void more(), pageError: failure, notice: notice?.key === key ? notice.message : undefined };
}
