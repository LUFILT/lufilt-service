import type { WorkspacePage } from '../routing/routes';
// 24px grid, consistent 1.7px stroke; decorative when used with a visible label.
export function NavigationIcon({ name }: {
    name: WorkspacePage | 'search';
}) {
    const shapes = { dashboard: <><rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/></>, monitor: <><circle cx="12" cy="12" r="9"/><path d="M3 12h5l2-5 4 10 2-5h5"/></>, projects: <><path d="M3 7V5a1 1 0 0 1 1-1h5l3 3h8a1 1 0 0 1 1 1v11a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z"/><path d="M3 10h18"/></>, studio: <><path d="m14 5 5 5M4 20l5-1L20 8a2.1 2.1 0 0 0 0-3l-1-1a2.1 2.1 0 0 0-3 0L5 15z"/></>, credits: <><rect x="3" y="5" width="18" height="14" rx="3"/><path d="M3 9h18m-5 5h2"/></>, account: <><circle cx="12" cy="8" r="3.5"/><path d="M5 21v-2a7 7 0 0 1 14 0v2"/></>, search: <><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/></> };
    return <svg viewBox="0 0 24 24" width="19" height="19" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{shapes[name]}</svg>;
}
