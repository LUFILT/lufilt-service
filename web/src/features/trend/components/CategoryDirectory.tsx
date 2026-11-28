import {useState} from 'react';
import {Button} from '../../../shared/ui/Button';
import {Input} from '../../../shared/ui/FormControl';
import {AsyncState} from '../../../shared/ui/AsyncState';
import type {ApiClient} from '../../../shared/api/client';
import type {Category} from '../categoryCatalog';
import type {useCategories} from '../hooks/useCategories';
import {useCategoryBriefs} from '../hooks/useCategoryBriefs';
import type {RoundSnapshot} from '../TrendPage';
import {dateKst} from './TrendVisuals';
import {TrendStateBadge} from './TrendStateBadge';
import {SignalShare} from '../../../shared/ui/SignalShare';
import type {Trends} from '../api';

const emptyCatalog:Category[]=[];
const count=(v:number|null|undefined)=>v==null?'—':v.toLocaleString('ko-KR');
function Arrow(){return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true"><path d="m9 6 6 6-6 6" strokeLinecap="round" strokeLinejoin="round"/></svg>;}
function FeaturedCategory({category,data,onClick}:{category:Category;data?:Trends;onClick:()=>void}){
 const topic=data?.items[0];
 return <button type="button" className="directory-item directory-featured-row" onClick={onClick} aria-label={`${category.name} 트렌드 보기${topic?`, 전망 상위 ${topic.name}`:''}, 전체 키워드 ${count(data?.summary.topicCount)}, 상승 ${count(data?.summary.risingCount)}`}>
  <span className="directory-name"><span className="directory-index num" aria-hidden="true">{String(category.displayOrder).padStart(2,'0')}</span>{category.name}</span>
  <span className="directory-topic">{topic?<><TrendStateBadge state={topic.state}/><span>{topic.name}</span></>:<span className="directory-muted">{data?'현재 키워드 없음':'—'}</span>}</span>
  <span className="directory-stat"><span className="directory-mobile-label">전체</span><strong className="signal-metric num">{count(data?.summary.topicCount)}</strong></span>
  <span className="directory-stat directory-rising"><span className="directory-mobile-label">상승</span><strong className="signal-metric num">{count(data?.summary.risingCount)}</strong></span>
  <span className="directory-share"><span className="directory-mobile-label">상승 비중</span><SignalShare total={data?.summary.topicCount} rising={data?.summary.risingCount}/></span><span className="directory-arrow"><Arrow/></span>
 </button>;
}
export function CategoryDirectory({client,catalog,snapshot,roundError,retryRound,roundRetryAt,onList}:{client:ApiClient;catalog:ReturnType<typeof useCategories>;snapshot:RoundSnapshot|null;roundError:string;retryRound:()=>void;roundRetryAt:number;onList:(id:string)=>void}){
 const [q,setQ]=useState('');
 const categories=catalog.data??emptyCatalog;
 const briefs=useCategoryBriefs(client,categories,snapshot);
 const data=snapshot&&!snapshot.meta.restricted?briefs.data:undefined;
 const rows=categories.filter(c=>c.name.toLocaleLowerCase().includes(q.trim().toLocaleLowerCase()));
 const nav=rows.filter(c=>c.inNav),other=rows.filter(c=>!c.inNav);
 const hasQuery=!!q.trim();
 return <main id="main-content" tabIndex={-1} className="main trend-directory">
  <header className="directory-heading"><div><h1 className="signal-title">분야 탐색</h1><p>분야별 주요 키워드와 상승 흐름</p></div><Button variant="secondary" onClick={()=>onList('')}>전체 트렌드 보기 <Arrow/></Button></header>
  <div className="directory-toolbar"><span className="directory-count">{catalog.data?`전체 ${categories.length}개 분야`:'분야 목록'}{hasQuery&&` · 검색 ${rows.length}개`}</span><div className="directory-search"><Input aria-label="분야 찾기" value={q} onChange={e=>setQ(e.target.value)} placeholder="분야 찾기" type="search"/></div></div>
  <AsyncState loading={catalog.status==='loading'} error={catalog.error} retryAt={catalog.retryAt} onRetry={catalog.retry}>
   {catalog.data&&<>
    {nav.length>0&&<section className="directory-featured" aria-label="주요 분야">
     <header className="directory-section-heading"><h2>주요 분야</h2><span>{snapshot?`${dateKst(snapshot.meta.roundAt)} 기준`:'공개 회차 확인 중'}</span></header>
     <div className="directory-table" aria-busy={!!snapshot&&!snapshot.meta.restricted&&briefs.status==='loading'}>
      <div className="directory-table-head" aria-hidden="true"><span>분야</span><span>7일 전망 상위 키워드</span><span>전체 키워드</span><span>상승 주제</span><span>상승 비중</span><span/></div>
      {nav.map(c=><FeaturedCategory key={c.categoryId} category={c} data={data?.[c.categoryId]} onClick={()=>onList(c.categoryId)}/>)}
     </div>
     {snapshot?.meta.restricted?<p className="directory-note">분야별 지표 · 데이터 이용 승인 대기</p>:roundError||briefs.error?<AsyncState error={roundError||briefs.error} retryAt={roundError?roundRetryAt:briefs.retryAt} onRetry={roundError?retryRound:briefs.retry}/>:<p className="directory-note">{data?'상승 비중 = 상승 주제 ÷ 전체 키워드 · 전체 키워드 수와 함께 확인':'분야별 지표를 확인하는 중입니다.'}</p>}
    </section>}
    {other.length>0&&<section className="directory-other" aria-label="그 외 분야"><header className="directory-section-heading"><h2>그 외 분야</h2><span>{other.length}개</span></header><div className="directory-other-grid">{other.map(c=><button type="button" key={c.categoryId} className="directory-item directory-other-link" onClick={()=>onList(c.categoryId)}><span>{c.name}</span><Arrow/></button>)}</div></section>}
    {!rows.length&&<div className="empty">{hasQuery?'검색 조건에 맞는 분야가 없습니다.':'등록된 분야가 없습니다.'} {hasQuery&&<Button onClick={()=>setQ('')}>검색 초기화</Button>}</div>}
   </>}
  </AsyncState>
 </main>;
}
