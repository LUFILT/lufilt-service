import type {MonitorFilters} from '../filters';
import { TrendStateBadge } from '../../trend/components/TrendStateBadge';
import { Button } from '../../../shared/ui/Button';
import { MonitorOverview } from './MonitorOverview';
import { NotificationsPanel } from './NotificationsPanel';
import type { ScreenNotifications } from '../hooks/useScreenNotifications';
import { ForecastDialog } from '../../trend/components/ForecastBasis';
import { useEffect, useRef, useState } from 'react';
import { ApiClient, query } from '../../../shared/api/client';
import { WorkspaceHeading } from '../../../shared/ui/WorkspaceShell';
import { ResourcePanel } from '../../../shared/ui/ResourcePanel';
import { CursorMore } from '../../../shared/ui/CursorMore';
import { useParsedPages } from '../../../shared/hooks/useApiResource';
import { WatchlistTable, WatchlistHeader } from './WatchlistTable';
import { SkeletonLines } from '../../../shared/ui/Skeleton';
import { dateKst } from '../../trend/components/TrendVisuals';
import { WatchAddDialog, WatchModeDialog } from './WatchDialogs';
import type { AlertMode } from '../api';
import type { WatchControl } from '../hooks/useWatchlist';
import { parseWatchPage, parseHistoryPage, watchIdentity, historyIdentity, compatibleWatch, compatibleHistory } from '../monitorDto';
import { WatchFilters, HistoryFilters } from './MonitorFilters';
const tabs = [['watch', '관심 키워드'], ['history', '상태 변화 기록'], ['notifications', '알림함']] as const;
export function MonitorPage({ client, scope, watch, onOpen, restricted = true, roundRevision = 0, initialTab = 'watch', notifications, onTabChange, filters, onFiltersChange }: {
    notifications: ScreenNotifications;
    filters: MonitorFilters;
    onFiltersChange: (patch: Partial<MonitorFilters>) => void;
    onTabChange: (tab: 'watch' | 'history' | 'notifications') => void;
    initialTab?: 'watch' | 'history' | 'notifications';
    client: ApiClient;
    scope: number;
    restricted?: boolean;
    roundRevision?: number;
    watch: WatchControl;
    onOpen: (id: string, roundAt: string) => void;
}) {
    const [forecastTopic, setForecastTopic] = useState<string | null>(null);
    const tab=initialTab;
    const {q,state,category,sort,limit,period,historyState}=filters;
    const [addOpen, setAddOpen] = useState(false), [selection, setSelection] = useState<{key:string; ids:string[]}>({key:"", ids:[]}), [modeDialog, setModeDialog] = useState<{
        ids: string[];
        name: string;
        initial: AlertMode;
    } | null>(null);
    const selectionKey = JSON.stringify([scope, q, state, category, sort, limit]);
    const checked = selection.key === selectionKey ? selection.ids : [];
    const setChecked = (update: string[] | ((ids: string[]) => string[])) => setSelection(old => ({ key: selectionKey, ids: typeof update === "function" ? update(old.key === selectionKey ? old.ids : []) : update }));
    const resource = useParsedPages(client, '/watchlist' + query({ q, state, category, sort, limit }), scope, parseWatchPage, watchIdentity, {workspace:false, revision:roundRevision, compatible:compatibleWatch});
    const history = useParsedPages(client, '/watchlist/history' + query({ period, state: historyState, limit: 6 }), scope, parseHistoryPage, historyIdentity, {workspace:false, revision:roundRevision, compatible:compatibleHistory});
    // 재조회 함수만 구독하여 리소스 객체의 변경으로 Effect가 재실행되는 것을 줄인다.
    const { retry: retryWatchlist } = resource;
    const signature = watch.ids.join(',');
    const previousSignature=useRef(signature);
    useEffect(() => {
        if (!watch.ready || previousSignature.current===signature) return;
        previousSignature.current=signature;
        retryWatchlist();
    }, [signature, watch.ready, retryWatchlist]);
    const changed = () => { resource.retry(); watch.retry(); };
    const limited = restricted || resource.data?.meta.restricted === true;
    return <div className="monitor-page"><WorkspaceHeading title="모니터링" description="관심 키워드의 상태·전망 변화와 급상승 알림을 확인합니다. 같은 키워드는 6시간에 한 번만 알립니다."><div className="monitor-heading-actions">{!limited && <Button onClick={() => setForecastTopic('all')}>지난 전망 검증 ↗</Button>}<Button variant="primary" onClick={() => setAddOpen(true)}>+ 키워드 추가</Button></div></WorkspaceHeading><MonitorOverview total={resource.data?.meta.total ?? null} changes={limited ? null : history.data?.meta.week ?? null} notifications={notifications} readOnly={watch.readOnly}/><div className="tabs23 monitor-tabs">{tabs.map(([k, l]) => <button key={k} className={tab === k ? 'active' : ''} aria-pressed={tab === k} onClick={() => { onTabChange(k); }}>{l}</button>)}</div>{tab === 'watch' ? <><WatchFilters filters={filters} onChange={onFiltersChange}/><div className="row23 batch23"><span>{checked.length}개 선택</span><Button size="small" disabled={!checked.length} onClick={() => setModeDialog({ ids: checked, name: `선택한 ${checked.length}개 키워드`, initial: 'INSTANT' })}>알림 일괄 변경</Button></div><section className="work-table" aria-label="관심 키워드 목록">
        <div role="table" aria-label="관심 키워드">
            <WatchlistHeader />
            <ResourcePanel resource={resource} stable="list" placeholder={<SkeletonLines rows={3}/>}>
                {data => <WatchlistTable rows={data.items} roundAt={data.meta.roundAt}
                    restricted={restricted || data.meta.restricted === true} watch={watch}
                    checked={checked} onChecked={(id, selected) => setChecked(old => selected ? Array.from(new Set([...old, id])).slice(0, 100) : old.filter(value => value !== id))}
                    onOpen={onOpen} onForecast={setForecastTopic}
                    onAlertMode={(id, name, initial) => setModeDialog({ ids: [id], name, initial })}/>}
            </ResourcePanel>
        </div>
    </section><CursorMore hasMore={!!resource.data?.nextCursor} busy={resource.busy} error={resource.pageError} onMore={resource.more}/></> : tab === 'history' ? <><HistoryFilters filters={filters} onChange={onFiltersChange}/><ResourcePanel resource={history} stable="list">{data => limited || data.meta.restricted === true ? <p className="empty">공개 승인 전입니다.</p> : data.items.length ? <div className="ws-card">{data.items.map(v => <div className="history-row" key={`${v.topicId}:${v.roundAt}`}><time>{dateKst(v.roundAt)}</time><div><button className="topic-name" onClick={() => onOpen(v.topicId, v.roundAt)}>{v.name}</button><p><TrendStateBadge state={v.fromState}/> → <TrendStateBadge state={v.toState}/></p></div><Button variant="ghost" size="small" onClick={() => onOpen(v.topicId, v.roundAt)}>상세 보기 ↗</Button></div>)}</div> : <div className="monitor-empty monitor-history-empty" role="status">상태 변화 기록이 없습니다.</div>}</ResourcePanel><CursorMore hasMore={!!history.data?.nextCursor} busy={history.busy} error={history.pageError} onMore={history.more}/></> : <NotificationsPanel client={client} scope={scope} notifications={notifications} readOnly={watch.readOnly} restricted={limited} onOpen={onOpen}/>}{tab === 'watch' && <div className="monitor-notes"><p className="monitor-comparison-note">전망 변화는 전일 저장값과 비교합니다. 자료가 없으면 비교 불가로 표시합니다.</p><p className="monitor-help">관심 키워드는 탐색 화면에서 저장할 수 있습니다.{watch.readOnly ? ' 시연에서는 실제 변경 요청을 차단합니다.' : ''}</p></div>}{addOpen && <WatchAddDialog client={client} scope={scope} readOnly={watch.readOnly} existing={watch.ids} onClose={() => setAddOpen(false)} onChanged={changed}/>} {forecastTopic && !restricted && resource.data?.meta.restricted !== true && <ForecastDialog client={client} topicId={forecastTopic === 'all' ? undefined : forecastTopic} revision={roundRevision} onClose={() => setForecastTopic(null)}/>} {modeDialog && <WatchModeDialog client={client} scope={scope} readOnly={watch.readOnly} {...modeDialog} onClose={() => { setModeDialog(null); setChecked([]); }} onChanged={changed}/>}</div>;
}
