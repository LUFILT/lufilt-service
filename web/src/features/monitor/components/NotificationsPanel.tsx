import { Button } from '../../../shared/ui/Button';
import { ApiClient } from '../../../shared/api/client';
import { useMutation } from '../../../shared/hooks/useMutation';
import { ResourcePanel } from '../../../shared/ui/ResourcePanel';
import { CursorMore } from '../../../shared/ui/CursorMore';
import { dateKst, stateLabel } from '../../trend/components/TrendVisuals';
import { markNotifications, type Notification } from '../notifications';
import type { ScreenNotifications } from '../hooks/useScreenNotifications';
export function notificationText(n: Notification, restricted: boolean) { if (restricted)
    return '관심 키워드 알림'; if (n.kind === 'TOPIC_SURGE')
    return `실시간 급상승${typeof n.payload.surgeRatio === 'number' && Number.isFinite(n.payload.surgeRatio) ? ` · ${n.payload.surgeRatio}배` : ''}`; return `${stateLabel(typeof n.payload.fromState === 'string' ? n.payload.fromState : null)} → ${stateLabel(typeof n.payload.toState === 'string' ? n.payload.toState : null)}`; }
export function NotificationsPanel({ client, scope, notifications, readOnly, restricted, onOpen }: {
    client: ApiClient;
    scope: number;
    notifications: ScreenNotifications;
    readOnly: boolean;
    restricted: boolean;
    onOpen: (id: string, roundAt: string) => void;
}) {
    const page = notifications.page;
    const mutation = useMutation(client, scope);
    const read = (ids: string[] | 'all') => { if (!readOnly)
        void mutation.run(() => markNotifications(client, ids), () => notifications.refresh()); };
    return <section className="ws-card notification-panel"><div className="ws-card-head"><div className="notification-heading"><h2>알림함</h2><span className="unread-count">읽지 않음 {page.data?.meta.unreadCount ?? '—'}건</span></div><Button size="small" disabled={readOnly || mutation.blocked || !page.data?.meta.unreadCount} onClick={() => read('all')}>모두 읽음</Button></div>{mutation.error && <p role="alert" className="status-banner">{mutation.error}</p>}<ResourcePanel resource={page} stable="list">{data => data.items.length ? data.items.map(n => <div className={`alert-row${n.readAt ? '' : ' is-unread'}`} key={n.notificationId}><span className="notification-dot" aria-hidden="true"/><div className="notification-body"><button className="topic-name" onClick={() => onOpen(n.topicId, n.roundAt)}>{n.topicName}</button><p>{notificationText(n, restricted)} · {dateKst(n.createdAt)}</p></div><span className="alert-meta">{n.readAt ? '읽음' : '새 알림'}</span>{!n.readAt && <Button size="small" disabled={readOnly || mutation.blocked} onClick={() => read([n.notificationId])}>읽음 처리</Button>}</div>) : <p className="empty">받은 알림이 없습니다.</p>}</ResourcePanel><CursorMore hasMore={!!page.data?.nextCursor} busy={page.busy} error={page.pageError} onMore={page.more}/></section>;
}
