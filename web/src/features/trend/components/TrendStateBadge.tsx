import { stateLabels } from '../api';

// All trend states share one badge geometry. The server state is authoritative.
export function TrendStateBadge({ state }: { state: string | null }) {
    const kind = state === 'EMERGING' || state === 'RISING' || state === 'PEAK' || state === 'DECLINING' || state === 'DORMANT' ? state : 'UNKNOWN';
    const label = kind === 'UNKNOWN' ? '판단 보류' : stateLabels[kind];
    return <span className="trend-state-badge" data-state={kind} role="img" aria-label={label} title={label}>
        {kind === 'EMERGING' ? <span aria-hidden="true">NEW</span> :
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
                {kind === 'RISING' ? <path d="M3 19l6-7 5 3 7-9m-7 0h7v7"/> :
                 kind === 'DECLINING' ? <path d="M3 5l6 7 5-3 7 9m-7 0h7v-7"/> :
                 kind === 'PEAK' ? <path d="M3 18l6-9h6l6 9"/> :
                 kind === 'DORMANT' ? <path d="M6 12h12"/> :
                 <><path d="M9 9a3 3 0 1 1 4 2.8c-.8.5-1 1.2-1 2.2"/><circle cx="12" cy="18" r=".8" fill="currentColor" stroke="none"/></>}
            </svg>}
    </span>;
}
