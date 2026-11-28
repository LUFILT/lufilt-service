import { useCallback, useEffect, useRef, useState } from 'react';
import { ApiClient, ApiError } from '../api/client';
import { describeError, retryAt } from '../api/errors';

interface MutationState { scope: number; busy: boolean; error: string; code: string; until: number }
const empty = (scope: number): MutationState => ({ scope, busy: false, error: '', code: '', until: 0 });

/** 변경 요청은 동기 잠금으로 중복 전송을 차단한다. 종료된 수명의 응답은 무시한다. */
export function useMutation(client: ApiClient, scope: number) {
    const lock = useRef<symbol | null>(null);
    const lifetime = useRef<symbol | null>(null);
    const [stored, setStored] = useState<MutationState>(() => empty(scope));
    const state = stored.scope === scope ? stored : empty(scope);
    const until = state.until;
    useEffect(() => {
        lifetime.current = Symbol('mutation');
        return () => { lifetime.current = null; lock.current = null; };
    }, [client, scope]);
    useEffect(() => {
        if (until <= Date.now()) return;
        const timer = window.setTimeout(() => setStored(old => old.scope === scope && old.until === until ? { ...old, until: 0 } : old), Math.min(until - Date.now(), 2147483647));
        return () => window.clearTimeout(timer);
    }, [scope, until]);
    const run = useCallback(async <T,>(action: () => Promise<T>, onSuccess: (value: T) => void) => {
        const owner = lifetime.current;
        const active = () => owner !== null && lifetime.current === owner && client.getSession().revision === scope;
        if (lock.current || !active() || until > Date.now()) return;
        const ticket = Symbol('request');
        lock.current = ticket;
        setStored({ ...empty(scope), busy: true });
        try {
            const value = await action();
            if (active()) onSuccess(value);
        } catch (error) {
            if (active()) setStored({ scope, busy: true, error: describeError(error), code: error instanceof ApiError ? (error.status === 412 ? 'EDIT_CONFLICT' : error.code) : 'UNKNOWN', until: retryAt(error) });
        } finally {
            if (lock.current === ticket) lock.current = null;
            if (active()) setStored(old => old.scope === scope ? { ...old, busy: false } : old);
        }
    }, [client, scope, until]);
    const clear = useCallback(() => setStored(old => old.scope === scope ? { ...old, error: '', code: '' } : old), [scope]);
    return { run, busy: state.busy, error: state.error, code: state.code, blocked: state.busy || until > Date.now(), clear };
}
