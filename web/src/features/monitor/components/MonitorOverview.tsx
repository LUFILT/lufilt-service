import type { ScreenNotifications } from '../hooks/useScreenNotifications';
// 로딩·정책 제한은 —, 관측된 0은 0으로 표시한다.
const metric = (value: unknown) => typeof value === 'number' && Number.isFinite(value) && value >= 0 ? value.toLocaleString('ko-KR') : '—';
export function MonitorOverview({ total, changes, notifications, readOnly }: {
    total: number | null;
    changes: number | null;
    notifications: ScreenNotifications;
    readOnly: boolean;
}) {
    const connection = readOnly ? '시연' : !notifications.enabled ? '끔' : notifications.state === 'connected' ? '연결됨' : notifications.state === 'stopped' ? '연결 중단' : '연결 중';
    return <section className="monitor-overview" aria-label="모니터링 요약"><dl className="monitor-metrics"><div><dt>관심 키워드</dt><dd><strong className="num">{metric(total)}</strong><span>개</span></dd><small>저장한 키워드</small></div><div><dt>최근 7일 변화</dt><dd><strong className="num">{metric(changes)}</strong><span>건</span></dd><small>상태 변화 기록</small></div></dl><div className="monitor-connection"><label className="monitor-switch"><input type="checkbox" checked={notifications.enabled} onChange={e => notifications.toggle(e.target.checked)}/><span className="switch-track" aria-hidden="true"/><span>화면 내 알림</span></label><span className="connection-state" role="status"><span className="connection-dot" data-connected={!readOnly && notifications.enabled && notifications.state === 'connected'} aria-hidden="true"/>{connection}</span></div></section>;
}
