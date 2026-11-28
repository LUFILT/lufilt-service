import {MetricValue,RankingSummary} from './components/TrendMetrics';
import {useEffect,useRef,useState} from 'react';
import {Button} from '../../shared/ui/Button';
import {Select} from '../../shared/ui/FormControl';
import {AsyncState} from '../../shared/ui/AsyncState';
import {SkeletonLines} from '../../shared/ui/Skeleton';
import {defaultFilters} from '../../shared/routing/routes';
import type {ApiClient} from '../../shared/api/client';
import type {WatchControl} from '../monitor/hooks/useWatchlist';
import type {useCategories} from './hooks/useCategories';
import {useFullTrendList,listHistoryKey} from './hooks/useFullTrendList';
import {CategorySidebar} from './components/CategorySidebar';
import {categoryName} from './categoryCatalog';
import {stateLabels,type Filters,type TrendItem} from './api';
import type {RoundSnapshot} from './TrendPage';
import {dateKst,format,RoundBanner} from './components/TrendVisuals';
import {TrendStateBadge} from './components/TrendStateBadge';
import {ComparePanel} from './components/ComparePanel';

interface Props {client:ApiClient;filters:Filters;catalog:ReturnType<typeof useCategories>;snapshot:RoundSnapshot|null;roundError?:string;retryRound:()=>void;watch:WatchControl;onFilter:(f:Filters)=>void;onOpen:(id:string,roundAt:string)=>void;onHome:()=>void;categoryMode:boolean}
const sorts=[['forecast','7일 전망순'],['growth','증가율순'],['increase','증가 건수순'],['videos','콘텐츠 수순'],['first_seen','첫 발견 최신순']];
const growth=(v:number|null)=>v===null?'비교 불가':`${v>0?'+':''}${format(v,'%')}`;
function ListRow({item,index,restricted,period,discovery,name,onOpen,watch,onCompare,selected,disabled}:{item:TrendItem;index:number;restricted:boolean;period:string;discovery:boolean;name:string;onOpen:()=>void;watch:WatchControl;onCompare:()=>void;selected:boolean;disabled:boolean}){
 return <div className="full-list-row full-list-grid" role="row" onClick={e=>{if(e.target instanceof Element&&!e.target.closest('button,a,input,select,textarea'))onOpen();}}><div className="full-list-rank num" role="cell">{String(index+1).padStart(2,'0')}</div>
  <div className="full-list-topic" role="cell">{!restricted&&<TrendStateBadge state={item.state}/>}<div><button className="full-list-topic-link" type="button" onClick={onOpen}>{item.name}</button><span className="full-list-category">{name}{discovery&&!restricted&&` · 첫 발견 ${dateKst(item.firstSeenAt)}`}</span></div></div>
  <div className="full-list-metric" role="cell"><span className="full-list-mobile-label">{period==='1d'?'24시간':'7일'} 콘텐츠</span><strong className="num"><MetricValue value={restricted?null:item.sampleCount} unit="건"/></strong></div>
  <div className="full-list-metric" role="cell"><span className="full-list-mobile-label">직전 기간 대비</span><strong className="num">{restricted?'—':growth(item.growthPct)}</strong></div>
  <div className="full-list-metric" role="cell"><span className="full-list-mobile-label">7일 전망</span><strong className="num"><MetricValue value={restricted?null:item.forecastScore} unit="점"/></strong></div>
  <div className="full-list-actions" role="cell"><button type="button" className="full-list-action" aria-label={`${item.name} 관심 ${watch.ids.includes(item.topicId)?'해제':'저장'}`} aria-pressed={watch.ids.includes(item.topicId)} disabled={!watch.ready||watch.busy||watch.readOnly} onClick={()=>watch.toggle(item.topicId)}>{watch.ids.includes(item.topicId)?'★':'☆'}</button><button type="button" className="full-list-action" aria-label={`${item.name} 비교`} aria-pressed={selected} disabled={disabled} onClick={onCompare}>비교</button></div>
 </div>;
}
export function TrendListPage({client,filters,catalog,snapshot,roundError,retryRound,watch,onFilter,onOpen,onHome,categoryMode}:Props){
 const result=useFullTrendList(client,filters,snapshot,retryRound),data=result.data;
 const rows=catalog.data??[],restricted=!!snapshot?.meta.restricted||!!data?.restricted;
 const key=listHistoryKey(filters);
 const [selection,setSelection]=useState<{key:string;ids:string[];open:boolean}>({key:'',ids:[],open:false});const selectionKey=key+data?.roundAt+restricted;
 const ids=selection.key===selectionKey?selection.ids:[],chosen=data?.items.filter(t=>ids.includes(t.topicId))??[];
 const comparable=!!data&&!!snapshot&&data.roundAt===snapshot.meta.roundAt&&!restricted;
 const restored=useRef<string|null>(null);useEffect(()=>{if(data&&result.restoreY!=null&&restored.current!==key){restored.current=key;window.scrollTo(0,result.restoreY);}},[data,key,result.restoreY]);
 const change=(patch:Partial<Filters>)=>{onFilter({...filters,...patch});};
 const roundAt = data?.roundAt ?? snapshot?.meta.roundAt;
 const title=filters.q?`‘${filters.q}’ 검색 결과`:filters.discovery?'새롭게 발견된 트렌드':filters.category?`${categoryName(rows,filters.category)} 트렌드`:'전체 트렌드';
 // 초기화는 선택 분야를 유지하고 조회 조건만 기본값으로 되돌린다.
 const reset=()=>onFilter({...defaultFilters,category:filters.category});
 const open=(id:string)=>{if(data){result.save();onOpen(id,data.roundAt);}};
 return <main id="main-content" tabIndex={-1} className="main trend-page-frame full-trend-list"><div className="trend-page-shell list-shell">
  <CategorySidebar catalog={catalog} selected={filters.category} onSelect={category=>change({category,discovery:false})} onHome={onHome}/>
  <div className="trend-page-main list-main">
  <header className="list-heading"><div><p className="trend-page-eyebrow">{categoryMode?'분야 탐색':'트렌드 탐색'}</p><h1 className="signal-title">{title}</h1></div><span className="list-round">{roundAt?`${dateKst(roundAt)} 기준`:'공개 회차 확인 중'}</span></header>
  {snapshot&&<RoundBanner meta={snapshot.meta}/>}
  <section className="list-controls" aria-label="트렌드 조회 조건">
   <div className="list-filter-row"><div className="list-states" aria-label="상태 필터">{[['','전체 상태'],...Object.entries(stateLabels).filter(([id])=>id!=='DORMANT')].map(([id,label])=><button type="button" key={id} aria-pressed={filters.state===id} onClick={()=>change({state:id,discovery:false})}>{label}</button>)}</div><div className="list-filter-actions"><div className="list-period" aria-label="조회 기간">{(['1d','7d'] as const).map(p=><button type="button" key={p} aria-pressed={filters.period===p} onClick={()=>change({period:p})}>{p==='1d'?'1일':'7일'}</button>)}</div><Select appearance="compact" aria-label="정렬" value={filters.sort} onChange={e=>change({sort:e.target.value})}>{sorts.map(([v,l])=><option key={v} value={v}>{l}</option>)}</Select><Button type="button" variant="ghost" size="small" onClick={reset}>조건 초기화</Button></div></div>
  </section>
  <section className="list-results" aria-label="트렌드 목록" aria-busy={result.loading}><header className="list-results-heading"><h2>조회 결과</h2>{!restricted&&<RankingSummary summary={data?.summary}/>}</header>
  {result.notice&&<p role="status" className="small muted">{result.notice}</p>}
  {data&&snapshot&&data.roundAt!==snapshot.meta.roundAt&&<div className="status-banner">이전 회차의 목록을 보고 있습니다. <Button onClick={result.retry}>최신 회차 보기</Button></div>}
  <div className="full-list-table" role="table" aria-label="트렌드 순위"><div className="full-list-head full-list-grid" role="row">{['순위','상태 · 키워드',`${filters.period==='1d'?'24시간':'7일'} 콘텐츠`,filters.period==='1d'?'직전 24시간 대비':'직전 7일 대비','7일 전망','작업'].map(h=><span role="columnheader" key={h}>{h}</span>)}</div>
   <AsyncState loading={!snapshot||result.loading} error={roundError||result.error} retryAt={result.retryAt} onRetry={roundError?retryRound:result.retry} placeholder={<div className="full-list-skeleton">{[0,1,2,3,4].map(i=><SkeletonLines key={i} rows={2}/>)}</div>}>
    {data&&!data.items.length&&<div className="full-list-empty"><h3>조건에 맞는 트렌드가 없습니다.</h3><p>다른 분야를 선택하거나 조회 조건을 초기화해 보세요.</p><Button onClick={reset}>조건 초기화</Button></div>}
    {data?.items.map((item,index)=><ListRow key={item.topicId} item={item} index={index} restricted={restricted} period={filters.period} discovery={!!filters.discovery} name={categoryName(rows,item.category)} onOpen={()=>open(item.topicId)} watch={watch} onCompare={()=>setSelection({key:selectionKey,ids:ids.includes(item.topicId)?ids.filter(i=>i!==item.topicId):[...ids,item.topicId],open:false})} selected={ids.includes(item.topicId)} disabled={!comparable||(ids.length>=3&&!ids.includes(item.topicId))}/>)}
   </AsyncState>
  </div>{watch.error&&<p role="alert">{watch.error}</p>}
  {result.failure&&<AsyncState error={result.failure.message} retryAt={result.failure.until} onRetry={()=>void result.more()}/>}
  {data&&data.nextCursor&&!result.failure&&<div className="list-pagination"><span>{data.items.length.toLocaleString('ko-KR')}개 표시</span><Button disabled={result.busy} onClick={()=>void result.more()}>{result.busy?'불러오는 중…':'더 보기'}</Button></div>}
  {comparable&&chosen.length>0&&<div className="compare-dock"><span>{chosen.length} / 3 선택</span><Button disabled={chosen.length<2} onClick={()=>setSelection({key:selectionKey,ids,open:true})}>비교하기</Button><Button onClick={()=>setSelection({key:selectionKey,ids:[],open:false})}>초기화</Button></div>}
  {comparable&&selection.key===selectionKey&&selection.open&&chosen.length>1&&data&&snapshot&&<ComparePanel client={client} items={chosen} roundAt={data.roundAt} revision={snapshot.revision} onClose={()=>setSelection({key:selectionKey,ids,open:false})}/>}
  </section>
  </div>
 </div></main>;
}
