import { useState } from 'react';
import { initialMonitorFilters, type MonitorFilters } from '../filters';
export type MonitorTab = 'watch' | 'history' | 'notifications';
interface MonitorView { scope: number; tab: MonitorTab; filters: MonitorFilters }
const initialView = (scope: number): MonitorView => ({ scope, tab: 'watch', filters: { ...initialMonitorFilters } });
/** 상세 이동 시 조회 조건은 유지하되 계정이 바뀌면 다른 사용자의 UI 상태를 복원하지 않는다. */
export function useMonitorView(scope: number) {
    const [stored, setStored] = useState<MonitorView>(() => initialView(scope));
    const view = stored.scope === scope ? stored : initialView(scope);
    const setTab = (tab: MonitorTab) => setStored(old => ({ ...(old.scope === scope ? old : initialView(scope)), tab }));
    const setFilters = (patch: Partial<MonitorFilters>) => setStored(old => {
        const previous = old.scope === scope ? old : initialView(scope);
        return { ...previous, filters: { ...previous.filters, ...patch } };
    });
    return { tab: view.tab, filters: view.filters, setTab, setFilters };
}
