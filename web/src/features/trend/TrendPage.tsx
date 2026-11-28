import {RankingSummary} from './components/TrendMetrics';
import {browseFilters} from '../../shared/routing/routes';
import {SkeletonLines} from '../../shared/ui/Skeleton';
import { Select } from '../../shared/ui/FormControl';
import { Button } from '../../shared/ui/Button';
import { MetricDialog } from './components/MetricDialog';
import { ForecastDialog } from './components/ForecastBasis';
import { useState,useMemo,useEffect,type ReactNode } from 'react';
import { ApiClient } from '../../shared/api/client';
import { AsyncState } from '../../shared/ui/AsyncState';
import type { ResourceState } from '../../shared/hooks/useResource';
import { categories, stateLabels, type Filters, type RoundMeta } from './api';
import { formatSurgeRatio, type SurgeRow } from './surge';
import { TrendSpotlights } from './components/TrendSpotlights';
import { useTrendList } from './hooks/useTrendList';
import { isCategoryOverview } from './categoryOverview';
import { CategoryRanking } from './components/CategoryRanking';
import { RoundBanner, TrendRanking, dateKst } from './components/TrendVisuals';
import { ComparePanel } from './components/ComparePanel';
import type { WatchControl } from '../monitor/hooks/useWatchlist';
export type RoundSnapshot = {
    meta: RoundMeta;
    revision: number;
};
function LiveRising({ snapshot, resource, retry, onOpen }: {
    snapshot: RoundSnapshot;
    resource: ResourceState<SurgeRow[]>;
    retry: () => void;
    onOpen: (id: string, roundAt: string) => void;
}) {
    const { meta } = snapshot;
    return <section className="live40" id="live40"><div className="live40-head"><h2 className="discover-section-title">실시간 급상승</h2><span className="live40-time">{dateKst(meta.roundAt)} 기준 · 최근 3시간 평균 대비</span></div>{meta.restricted ? <div className="empty">공개 승인 전입니다.</div> : <AsyncState loading={resource.status === 'loading'} error={resource.error} retryAt={resource.retryAt} onRetry={retry} empty={resource.data?.length === 0}><ol className="live40-list">{resource.data?.map(v => <li key={v.id}><button className="live40-item" onClick={() => onOpen(v.id, meta.roundAt)}><span className="live40-rank">{v.rank}</span><span className="live40-body"><span className="live40-name">{v.name}</span><span className="live40-meta">{categories[v.category] ?? v.category}<b className="live40-up">{formatSurgeRatio(v.ratio)}</b></span></span></button></li>)}</ol></AsyncState>}</section>;
}
type RankingTotals = {topicCount:number|null;newCount:number|null;risingCount:number|null};
// 이 조건은 분야별 순위에만 적용한다. 추천 패널의 조회 조건과 분리한다.
function RankingFilters({filters,onChange}:{filters:Filters;onChange:(patch:Partial<Filters>)=>void}) {
    return <div className="discover-ranking-controls" role="group" aria-label="분야별 순위 조회 조건"><Select appearance="compact" aria-label="상태" value={filters.state} onChange={e => onChange({ state: e.target.value, discovery: false })}><option value="">전체 상태</option>{Object.entries(stateLabels).filter(([k]) => k !== 'DORMANT').map(([k, v]) => <option key={k} value={k}>{v}</option>)}</Select><div className="seg">{(['1d', '7d'] as const).map(p => <button key={p} className={p === filters.period ? 'active' : ''} aria-pressed={p === filters.period} onClick={() => onChange({ period: p })}>{p === '1d' ? '1일' : '7일'}</button>)}</div><Select appearance="compact" aria-label="정렬" value={filters.sort} onChange={e => onChange({ sort: e.target.value })}>{[['growth', '증가율순'], ['increase', '증가 건수순'], ['videos', '광고 표시 없는 영상 수순'], ['forecast', '7일 전망순'], ['first_seen', '첫 발견 최신순']].map(([k, v]) => <option key={k} value={k}>{v}</option>)}</Select></div>;
}

// 최초 로딩과 조회 성공에 동일한 제목 구조를 사용해 위치 변화를 줄인다.
function RankingHeading({title,overview,restricted,summary,controls}:{title:string;overview:boolean;restricted:boolean;summary?:RankingTotals;controls:ReactNode}) {
    return <div className={`section-bar ranking-section-heading${overview ? ' ranking-section-heading--briefing' : ''}`} id="ranking-section">
        <div className="ranking-query-row">
            <div className="ranking-title-group">
                <h2 className={`discover-section-title${overview ? ' spotlight-title spotlight-title--briefing' : ''}`}>{title}</h2>
                {!restricted && <RankingSummary summary={summary}/>}
            </div>
            {controls}
        </div>
    </div>;
}
function RankingSkeleton({overview,catalog}:{overview:boolean;catalog:import('./categoryCatalog').Category[]}) {
 const nav = catalog.filter(c => c.inNav);
 const keys = nav.length ? nav.map(c => c.categoryId) : ['0','1','2','3'];
 return overview ? <div className="category-ranking-grid" aria-hidden="true">{keys.map(key=><div className="category-ranking-card category-ranking-placeholder" key={key}><SkeletonLines rows={3}/></div>)}</div> : <div className="discovery-skeleton-ranking">{Array.from({length:5},(_,i)=><SkeletonLines key={i} rows={2}/>)}</div>;
}
function DiscoverySkeleton({search,restricted,overview,controls,catalog}:{search:boolean;restricted:boolean;overview:boolean;controls:ReactNode;catalog:import('./categoryCatalog').Category[]}){
 return <div className="discovery-skeleton">{!restricted&&<section className="live40"><div className="live40-head"><h2 className="discover-section-title">실시간 급상승</h2></div><div className="live40-list">{Array.from({length:5},(_,i)=><SkeletonLines key={i} rows={2}/>)}</div></section>}{!search&&!restricted&&<div className="discovery-skeleton-spotlights">{['앞으로 7일, 상승 전망','새롭게 발견된 트렌드'].map((title,index)=><section key={title}><h2 className={`discover-section-title spotlight-title ${index===0?'spotlight-title--forecast':'spotlight-title--discovery'}`}>{title}</h2><div className={index===0?'spot-grid discovery-skeleton-cards':'fresh-grid discovery-skeleton-cards'}>{Array.from({length:3},(_,i)=><article key={i} className={index===0?`spot-card spot-${i+1}`:'fresh-card'}><SkeletonLines/></article>)}</div></section>)}</div>}<RankingHeading title={search?'검색 결과':overview?'분야별 트렌드 브리핑':'분야별 트렌드 순위'} overview={overview} restricted={restricted} controls={controls}/><RankingSkeleton overview={overview} catalog={catalog}/></div>;
}
export function TrendPage({ client, filters, snapshot: latest, onFilter, onOpen, onStudio, watch, readOnly = false, roundError, retryRound, roundRetryAt, catalog, onList }: {
    catalog: import('./categoryCatalog').Category[];
    onList:(filters:Filters)=>void;
    readOnly?: boolean;
    client: ApiClient;
    filters: Filters;
    snapshot: RoundSnapshot | null;
    roundError?: string;
    retryRound?: () => void;
    roundRetryAt?: number;
    onFilter: (filters: Filters) => void;
    onOpen: (id: string, roundAt: string) => void;
    onStudio: () => void;
    watch: WatchControl;
}) {
    // 이어 읽는 동안 현재 회차가 바뀌어도 목록과 보조 카드의 회차를 함께 고정한다.
    const filterKey = JSON.stringify(filters);
    const [pin, setPin] = useState<{
        key: string;
        snapshot: RoundSnapshot;
    } | null>(null);
    const validPin = !!latest && !!pin && pin.key === filterKey && pin.snapshot.meta.restricted === latest.meta.restricted && JSON.stringify(pin.snapshot.meta.platformStatus) === JSON.stringify(latest.meta.platformStatus);
    useEffect(()=>{if(pin&&!validPin)setPin(null);},[pin,validPin]);
    const snapshot = validPin && pin ? pin.snapshot : latest;
    const navIds=useMemo(()=>catalog.filter(c=>c.inNav).map(c=>c.categoryId),[catalog]);
    const result = useTrendList(client, filters, catalog.length?snapshot:null,navIds,()=>{setPin(null);retryRound?.();});
    const data = result.data;
    const overview = isCategoryOverview(filters) && !snapshot?.meta.restricted && !data?.restricted;
    const Ranking = overview ? CategoryRanking : TrendRanking;
    const [info, setInfo] = useState<'metrics' | 'forecast' | null>(null);
    const [selection, setSelection] = useState<{
        key: string;
        ids: string[];
    }>({ key: '', ids: [] }), [showCompare, setShowCompare] = useState(false);
    const comparable = !!snapshot && !!latest && snapshot.meta.roundAt === latest.meta.roundAt;
    const key = JSON.stringify([snapshot?.meta.roundAt, snapshot?.revision, filters]);
    const chosen = selection.key === key ? selection.ids : [];
    const compareItems = data?.items.filter(t => chosen.includes(t.topicId)) ?? [];
    const toggleCompare = (id: string) => setSelection({ key, ids: chosen.includes(id) ? chosen.filter(x => x !== id) : chosen.length < 3 ? [...chosen, id] : chosen });
    const change = (patch: Partial<Filters>) => {
        const next=browseFilters(filters,patch);
        if(JSON.stringify(next)===filterKey)return;
        setPin(null); setShowCompare(false); onFilter(next);
    };
    const showRanking = (patch: Partial<Filters>) => onList(browseFilters(filters,patch));
    const more = () => { if(!snapshot)return; setPin({ key: filterKey, snapshot }); void result.more(); };
    const rankingControls = <RankingFilters filters={filters} onChange={change}/>;
    return <main id="main-content" tabIndex={-1} className="main"><section className="page active discover-page" id="discoverPage"><div className="discover-hero"><div className="hero-top"><div className="discover-title"><h1 className="signal-title">트렌드 탐색</h1><p className="discover-intro">지금 증가하는 키워드와 앞으로 7일의 상승 전망을 확인하세요.</p><p className="date-label">{snapshot?`${dateKst(snapshot.meta.roundAt)} 기준 · 대한민국`:'공개 회차 확인 중 · 대한민국'}</p></div><div className="toolbar"><Button variant="ghost" size="small" onClick={()=>document.getElementById('ranking-section')?.scrollIntoView({block:'start'})}>분야별 트렌드 ↓</Button><Button size="small" onClick={() => setInfo('metrics')}>지표 안내</Button>{<Button size="small" disabled={!snapshot||snapshot.meta.restricted} onClick={() => setInfo('forecast')}>지난 전망 검증</Button>}</div></div></div><div className="discovery-body">{snapshot&&<RoundBanner meta={snapshot.meta}/ >}{validPin && snapshot && latest && snapshot.meta.roundAt !== latest.meta.roundAt && <div className="status-banner">새 회차가 공개됐습니다. 현재 목록은 이어 읽던 회차를 유지합니다. <Button size="small" onClick={() => setPin(null)}>최신 회차 보기</Button></div>}
 <AsyncState loading={!result.panelsReady && result.status !== 'error'} error={roundError||(!result.panelsReady?(result.error||result.panelError):undefined)} retryAt={snapshot?(result.panelError?result.panelRetryAt:result.retryAt):roundRetryAt} onRetry={snapshot?(result.panelError?result.retryPanels:result.retry):retryRound} placeholder={<DiscoverySkeleton catalog={catalog} search={!!filters.q} restricted={snapshot?.meta.restricted??false} overview={overview} controls={rankingControls}/ >}>{result.panels && snapshot && <>{!result.panelsRestricted && !snapshot.meta.restricted && <LiveRising snapshot={snapshot} resource={result.panels.live} retry={result.retryPanels} onOpen={onOpen}/>}<div className="overview discover-overview" id="discoverOverview">{!filters.q && <TrendSpotlights readOnly={readOnly} meta={{ ...snapshot.meta, restricted: snapshot.meta.restricted || result.panelsRestricted }} forecast={result.panels.forecast} fresh={result.panels.fresh} retry={result.retryPanels} filters={filters} onFilter={showRanking} onOpen={onOpen}/>}</div><RankingHeading title={filters.q?`'${filters.q}' 검색 결과`:overview?'분야별 트렌드 브리핑':'분야별 트렌드 순위'} overview={overview} restricted={snapshot.meta.restricted||result.panelsRestricted||!!data?.restricted} summary={data?.summary} controls={rankingControls}/><AsyncState loading={result.status==='loading'} error={result.error} retryAt={result.retryAt} onRetry={result.retry} placeholder={<RankingSkeleton overview={overview} catalog={catalog}/>}>{data&&<>{watch.error && <p className="status-banner" role="alert">{watch.error} <Button size="small" onClick={watch.retry}>다시 조회</Button></p>}{!data.restricted && !snapshot.meta.restricted && comparable && showCompare && compareItems.length > 1 && <ComparePanel client={client} items={compareItems} roundAt={data.roundAt} revision={snapshot.revision} onClose={() => setShowCompare(false)}/>}<div id="discoverResults" className="discover-results"><Ranking catalog={catalog} items={data.items} period={filters.period} restricted={data.restricted || snapshot.meta.restricted} onOpen={id => onOpen(id, data.roundAt)} onCategory={category => onList({...filters,q:'',category,sort:'forecast',discovery:false,state:''})} renderActions={item => <><button className="iconbtn" aria-label={`${item.name} 관심 ${watch.ids.includes(item.topicId) ? '해제' : '저장'}`} aria-pressed={watch.ids.includes(item.topicId)} disabled={!watch.ready || watch.busy || watch.readOnly} onClick={() => watch.toggle(item.topicId)}>{watch.ids.includes(item.topicId) ? '★' : '☆'}</button><button className="iconbtn ranking-compare-button" aria-label={`${item.name} 비교`} title="키워드 비교" aria-pressed={chosen.includes(item.topicId)} disabled={!comparable || data.restricted || snapshot.meta.restricted || (chosen.length >= 3 && !chosen.includes(item.topicId))} onClick={() => toggleCompare(item.topicId)}>비교</button></>}/></div>{result.notice&&<p role="status" className="small muted">{result.notice}</p>}{result.pageError && <AsyncState error={result.pageError.message} retryAt={result.pageError.until} onRetry={more}/>} {data.nextCursor && !result.pageError && <div className="page-more ranking-pagination"><span className="small muted">현재 {data.items.length.toLocaleString('ko-KR')}개 표시</span><Button disabled={result.busy} onClick={more}>{result.busy?'불러오는 중…':'더 보기'}</Button></div>}
 {/* 하단 CTA도 현재 조회 결과의 일부로 렌더링한다. 로딩·오류 중 먼저 노출하지 않는다. */}
 {!data.restricted && !snapshot.meta.restricted && comparable && compareItems.length > 0 && <div className="compare-dock"><span>{compareItems.length} / 3 키워드 선택</span><Button disabled={compareItems.length < 2} onClick={() => { setShowCompare(true); document.getElementById('discoverResults')?.scrollIntoView({ block: 'start' }); }}>비교하기</Button><Button onClick={() => { setSelection({ key, ids: [] }); setShowCompare(false); }}>초기화</Button></div>}<section className="studio-band33"><div><h2 className="discover-section-title">트렌드를 콘텐츠 기획으로</h2><p>발견한 키워드를 Studio에서 활용하세요.</p></div><Button variant="studio" onClick={onStudio}>Studio 열기 ↗</Button></section></>}</AsyncState></>}</AsyncState></div></section>{info === 'metrics' && <MetricDialog onClose={() => setInfo(null)}/>}{info === 'forecast' && snapshot && !snapshot.meta.restricted && <ForecastDialog client={client} revision={snapshot.revision} onClose={() => setInfo(null)}/>}</main>;
}
