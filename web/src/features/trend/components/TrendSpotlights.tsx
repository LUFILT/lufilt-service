import { TrendStateBadge } from './TrendStateBadge';
import { Button } from '../../../shared/ui/Button';
import { CoverArt } from './CoverArt';
import type { ResourceState } from '../../../shared/hooks/useResource';
import { ResourcePanel } from '../../../shared/ui/ResourcePanel';
import { categories, type Filters, type TrendItem, type RoundMeta, type Trends } from '../api';
import { format, dateKst, Spark } from './TrendVisuals';
function Cover({ cover, onOpen, readOnly = false, rank, category, index = 0 }: {
    category: string;
    index?: number;
    readOnly?: boolean;
    rank?: number;
    cover: NonNullable<TrendItem['covers']>[number] | undefined;
    onOpen: () => void;
}) { return <button type="button" className={`cv${rank !== undefined ? ' spot-cv' : ''}`} onClick={onOpen} aria-label={cover?.title ?? '주제 상세'}><span className="cv-media">{readOnly && cover && <CoverArt category={category} index={index}/>}{!readOnly && cover?.platform === 'YOUTUBE' && /^[A-Za-z0-9_-]{11}$/.test(cover.externalId) && <img src={`https://i.ytimg.com/vi/${cover.externalId}/mqdefault.jpg`} alt="" loading="lazy" onError={e => { e.currentTarget.style.display = 'none'; }}/>}</span>{rank !== undefined && <span className="cv-rank">{rank}</span>}<span className="cv-label">{cover ? (readOnly ? '시연용 이미지' : '참고 콘텐츠') : '대표 콘텐츠 없음'}</span>{cover && !readOnly && <span className="cover-title" title={cover.title}>{cover.title}</span>}</button>; }
function Meta({ item }: {
    item: TrendItem;
}) { return <div className="vs-meta"><span>{categories[item.category] ?? item.category}</span>{item.state && <TrendStateBadge state={item.state}/>}</div>; }
function ForecastCard({ item, index, onOpen, readOnly }: {
    readOnly: boolean;
    item: TrendItem;
    index: number;
    onOpen: () => void;
}) { return <article className={`spot-card spot-${index + 1}`}><Cover category={item.category} index={index} cover={item.covers?.[0]} onOpen={onOpen} readOnly={readOnly} rank={index + 1}/><div className="spot-head"><Meta item={item}/><button className="topic-name spot-name" onClick={onOpen}>{item.name}</button><p className="spot-desc">{item.description}</p></div><div className="spot-figures"><div className="spot-score"><strong className="num">{format(item.forecastScore, '점')}</strong><span>7일 상승 점수</span><small className="forecast-delta">전일 대비 {format(item.forecastDelta ?? null, '점')}</small></div><div className="spot-trend"><div className="vs-spark"><Spark values={item.daily}/></div><span>최근 7일 콘텐츠 추이</span></div></div><div className="spot-foot"><span>광고 표시 없는 영상 {format(item.sampleCount, '건')} · {format(item.growthPct, '%')} · 광고 표시 {format(item.adRatio == null ? null : item.adRatio * 100, '%')}</span></div></article>; }
function FreshCard({ item, onOpen, readOnly }: {
    readOnly: boolean;
    item: TrendItem;
    onOpen: () => void;
}) { return <article className="fresh-card"><div className={`fresh-covers cover-count-${Math.min(3, item.covers?.length || 1)}`}>{item.covers?.length ? item.covers.slice(0, 3).map((c, i) => <Cover category={item.category} index={i} key={`${c.platform}:${c.externalId}`} cover={c} onOpen={onOpen} readOnly={readOnly}/>) : <Cover category={item.category} readOnly={readOnly} cover={undefined} onOpen={onOpen}/>}</div><div className="fresh-body"><Meta item={item}/><button className="topic-name fresh-name" onClick={onOpen}>{item.name}</button><p className="fresh-sub">첫 발견 {dateKst(item.firstSeenAt)} · {format(item.channels7d ?? null, '개 채널')}</p><div className="fresh-row"><strong className="num">{format(item.sampleCount, '건')}</strong><span>최근 7일 광고 표시 없는 영상</span></div></div></article>; }
export function TrendSpotlights({ meta, forecast, fresh, retry, onOpen, onFilter, filters, readOnly = false }: {
    readOnly?: boolean;
    meta: RoundMeta;
    forecast: ResourceState<Trends>;
    fresh: ResourceState<Trends>;
    retry: () => void;
    onOpen: (id: string, roundAt: string) => void;
    onFilter: (f: Filters) => void;
    filters: Filters;
}) {
    if (meta.restricted || forecast.data?.restricted || fresh.data?.restricted)
        return <div className="status-banner">상승 전망 및 신규 트렌드 · 데이터 이용 승인 대기</div>;
    return <div className="vs-wrap"><section className="vs-sec"><div className="vs-head"><h2 className="discover-section-title spotlight-title spotlight-title--forecast">앞으로 7일, 상승 전망</h2><Button variant="ghost" onClick={() => onFilter({ ...filters, sort: 'forecast', period: '7d', discovery: false, state: '' })}>전망 전체 ↗</Button></div><ResourcePanel resource={{...forecast,retry}}>{r => r.items.length ? <div className="spot-grid">{r.items.map((item, index) => <ForecastCard key={item.topicId} item={item} index={index} readOnly={readOnly} onOpen={() => onOpen(item.topicId, meta.roundAt)}/>)}</div> : <div className="empty">전망 데이터가 없습니다.</div>}</ResourcePanel></section><section className="vs-sec discovery-section"><div className="vs-head"><h2 className="discover-section-title spotlight-title spotlight-title--discovery">새롭게 발견된 트렌드</h2><Button variant="ghost" onClick={() => onFilter({ ...filters, sort: 'first_seen', period: '7d', state: 'EMERGING', discovery: true })}>신규 전체 ↗</Button></div><ResourcePanel resource={{...fresh,retry}}>{r => r.items.length ? <div className="fresh-grid">{r.items.map(item => <FreshCard key={item.topicId} item={item} readOnly={readOnly} onOpen={() => onOpen(item.topicId, meta.roundAt)}/>)}</div> : <div className="empty">신규 트렌드가 없습니다.</div>}</ResourcePanel></section></div>;
}
