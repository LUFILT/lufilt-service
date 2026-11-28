import { TrendStateBadge } from './TrendStateBadge';
import { Button } from '../../../shared/ui/Button';
import type {ReactNode} from 'react';
import {categories,stateLabels,type RoundMeta,type TrendItem} from '../api';
export const stateLabel=(value:string|null)=>value?stateLabels[value]??'판단 보류':'판단 보류';
export const format=(value:number|null,unit='')=>value===null?'—':`${new Intl.NumberFormat('ko-KR',{maximumFractionDigits:1}).format(value)}${unit}`;
export function dateKst(value:string){const date=new Date(value);return Number.isNaN(date.getTime())?'시각 확인 필요':new Intl.DateTimeFormat('ko-KR',{timeZone:'Asia/Seoul',dateStyle:'medium',timeStyle:'short'}).format(date);}
export function RoundBanner({meta}:{meta:RoundMeta}){return <>{meta.restricted&&<div className="status-banner">데이터 이용 승인 대기 · 현재 공개 범위의 자료 제공</div>}{meta.degraded&&<div className="status-banner">마지막 정상 회차 · {dateKst(meta.roundAt)} · 약 {Math.max(0,Math.floor((Date.now()-Date.parse(meta.roundAt))/60000))}분 전 결과</div>}{meta.transitionsHeld&&<div className="status-banner">상태 변화 판정이 보류되었습니다.</div>}{Object.entries(meta.platformStatus).filter(([,v])=>v!=='OK'&&v!=='DISABLED').map(([k,v])=><div key={k} className="status-banner">{k} · {v==='DELAYED'?'수집 지연':'상태 확인 필요'}</div>)}</>;}
export function Spark({values}:{values:(number|null)[]}){if(values.length<2||!values.some(v=>v!==null))return <span className="muted small">—</span>;const max=Math.max(1,...values.filter((v):v is number=>v!==null));const paths:{key:number;points:string}[]=[];let part:string[]=[];values.forEach((v,i)=>{if(v===null){if(part.length)paths.push({key:i,points:part.join(' ')});part=[];}else part.push(`${3+i*78/(values.length-1)},${23-v*20/max}`);});if(part.length)paths.push({key:values.length,points:part.join(' ')});return <svg className="ranking-line34" viewBox="0 0 84 26" role="img" aria-label="최근 7일 추이">{paths.map(p=><polyline key={p.key} points={p.points} fill="none" stroke="currentColor" strokeWidth="1.7"/>)}</svg>;}
export const natureLabel=(value:string|null)=>({ORGANIC:'자발 확산',AD_IGNITED:'광고 후 확산',AD_DRIVEN:'광고 주도',FLASH:'단기 반응'} as Record<string,string>)[value??'']??'판단 보류';
// 관측값이 없는 날은 막대를 채우지 않는다. 0건과 미수집을 구분한다.
export function CountBars({values}:{values:(number|null)[]}){if(!values.length||!values.some(v=>v!==null))return <span className="small muted">—</span>;const max=Math.max(1,...values.filter((v):v is number=>v!==null)),step=84/values.length;return <svg viewBox="0 0 84 30" width="84" height="30" role="img" aria-label="최근 7일 콘텐츠 추이">{values.map((v,i)=>v===null?<rect key={i} x={i*step+1} y="4" width={Math.max(1,step-3)} height="24" fill="none" stroke="var(--brand-line)" strokeDasharray="2 2"/>:<rect key={i} x={i*step+1} y={28-v*24/max} width={Math.max(1,step-3)} height={v*24/max} rx="1" fill={i===values.length-1?'var(--color-chart-strong)':'var(--color-chart-light)'}/>)}</svg>;}
// 일별 건수는 주제별 최대값으로 정규화한다. 누락과 0건은 구분한다.
function RankingDailyChart({values}:{values:(number|null)[]}) {
 const daily = values.slice(-7);
 if (!daily.length || !daily.some(value => value !== null)) return <span className="small muted">자료 없음</span>;
 const max = Math.max(1, ...daily.filter((value):value is number => value !== null));
 const step = 96 / daily.length;
 const barWidth = Math.min(10, step - 3);
 const label = `최근 7일 일별 광고 표시 없는 콘텐츠 수, 오래된 날부터 ${daily.map(value => value === null ? '미수집' : `${value}건`).join(', ')}. 주제별 최대값 기준.`;
 return <svg className="ranking-daily-chart" viewBox="0 0 98 30" role="img" aria-label={label}>
  <title>{label}</title>
  <path d="M1 27.5H97" stroke="var(--color-border-default)" fill="none"/>
  {daily.map((value,index)=>{
   const x = 1 + index * step + (step - barWidth) / 2;
   if(value === null) return <rect key={index} x={x} y="21" width={barWidth} height="6" rx="1" fill="none" stroke="var(--color-text-secondary)" strokeDasharray="2 2"/>;
   const height = Math.max(1.5, value / max * 25);
   return <rect key={index} x={x} y={27-height} width={barWidth} height={height} rx="1.5" fill={index===daily.length-1?'var(--color-text-secondary)':'var(--color-chart-light-neutral)'}/>;
  })}
 </svg>;
}
function growthLabel(value:number|null){return value===null?'비교 불가':`${value>0?'+':''}${format(value,'%')}`;}
export function TrendRow({item,index,period,restricted,onOpen,actions}:{item:TrendItem;index:number;period:'1d'|'7d';restricted:boolean;onOpen:()=>void;actions?:ReactNode}) {
 const comparison = period === '1d' ? '직전 24시간 대비' : '직전 7일 대비';
 return <div className="topic-row" data-status={item.state??undefined} role="row">
  <div className="topic-rank num" role="cell">{String(index+1).padStart(2,'0')}</div>
  <div className="ranking-state" role="cell">{restricted?'—':<TrendStateBadge state={item.state}/>}</div>
  <div className="topic-title-wrap" role="cell">
   <div className="ranking-topic-name"><button className="topic-name" onClick={onOpen}>{item.name}</button></div>
   {item.description&&<p className="topic-desc">{item.description}</p>}
  </div>
  <div className="topic-data search" role="cell">
   <span className="ranking-mobile-label">광고 표시 없는 콘텐츠 수</span>
   <div className="ranking-count"><strong>{restricted?'—':format(item.sampleCount,'건')}</strong><span className="ranking-growth" aria-label={`${comparison} ${growthLabel(item.growthPct)}`}>{restricted?'정책 제한':growthLabel(item.growthPct)}</span><span className="ranking-mobile-comparison">{comparison}</span></div>
  </div>
  <div className="ranking-trend" role="cell"><span className="ranking-mobile-label">최근 7일 추이</span>{restricted?'—':<RankingDailyChart values={item.daily}/>}</div>
  <div className="ad23" role="cell"><span className="ranking-mobile-label">광고 비율</span><strong>{restricted?'—':format(item.adRatio==null?null:item.adRatio*100,'%')}</strong></div>
  <div className="topic-data video" role="cell"><span className="ranking-mobile-label">7일 전망</span><strong>{restricted?'—':format(item.forecastScore,'점')}</strong></div>
  <div className="topic-note" role="cell"><span className="ranking-mobile-label">트렌드 성격</span>{restricted?'정책 제한':natureLabel(item.trendType)}</div>
  <div className="row-actions" role="cell">{actions}<Button variant="ghost" size="small" onClick={onOpen}>상세 ›</Button></div>
 </div>;
}
export function TrendRanking({items,period,restricted,onOpen,onCategory,renderActions}:{catalog?:import('../categoryCatalog').Category[];items:TrendItem[];period:'1d'|'7d';restricted:boolean;onOpen:(id:string)=>void;onCategory:(category:string)=>void;renderActions?:(item:TrendItem)=>ReactNode}){
 // 제한 모드에서는 순위·상태·지표가 남지 않도록 전용 목록을 사용한다.
 if(restricted)return items.length?<div className="topics">{items.map(item=><div className="restricted-row" key={item.topicId}><div><span className="small muted">{categories[item.category]??item.category} · 첫 발견 {dateKst(item.firstSeenAt)}</span><button className="topic-name" onClick={()=>onOpen(item.topicId)}>{item.name}</button><p className="small muted">{item.description}</p></div><Button size="small" onClick={()=>onOpen(item.topicId)}>근거 영상 보기 ↗</Button></div>)}</div>:<div className="empty">검색 결과가 없습니다.</div>;
 const groups=new Map<string,{item:TrendItem;index:number}[]>();items.forEach((item,index)=>{const rows=groups.get(item.category)??[];rows.push({item,index});groups.set(item.category,rows);});
 if(!items.length)return <div className="empty">검색 결과가 없습니다.</div>;
 return <>{Array.from(groups.entries()).map(([category,rows])=><section className="sector-group" key={category}><div className="sector-heading"><strong>{categories[category]??category}</strong><button onClick={()=>onCategory(category)}>{categories[category]??category}만 보기 ›</button></div><div className="topics" role="table" aria-label={`${categories[category]??category} 트렌드 순위`}><div className="topic-head" role="row"><span role="columnheader">순위</span><span role="columnheader">상태</span><span role="columnheader">키워드</span><span role="columnheader">광고 표시 없는 콘텐츠 수<small>{period==='1d'?'직전 24시간 대비':'직전 7일 대비'}</small></span><span role="columnheader">최근 7일 추이<small>일별 건수</small></span><span role="columnheader">광고 비율</span><span role="columnheader">7일 전망<small>상승 점수</small></span><span role="columnheader">트렌드 성격</span><span role="columnheader">작업</span></div>{rows.map(({item,index})=><TrendRow key={item.topicId} item={item} index={index} period={period} restricted={restricted} onOpen={()=>onOpen(item.topicId)} actions={renderActions?.(item)}/>)}</div></section>)}</>;
}
