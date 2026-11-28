import {ApiClient,object,query} from '../../shared/api/client';
import {describeError,retryAt} from '../../shared/api/errors';
import type {ResourceState} from '../../shared/hooks/resourceState';
import {round,trends,type Filters,type RoundMeta,type Trends} from './api';
import {parseSurgeRows,type SurgeRow} from './surge';

export interface DiscoveryResult {
 ranking:Trends;
 live:ResourceState<SurgeRow[]>;
 forecast:ResourceState<Trends>;
 fresh:ResourceState<Trends>;
}
async function settle<T>(load:()=>Promise<T>):Promise<ResourceState<T>>{
 try{return {status:'success',data:await load()};}
 catch(error){return {status:'error',error:describeError(error),retryAt:retryAt(error)};}
}
const skipped=<T,>():ResourceState<T>=>({status:'success'});

// 같은 조회 조건과 회차의 패널을 병렬 조회하고 하나의 결과로 커밋한다.
// 보조 패널 오류는 독립적으로 표시하며, 정책 제한 응답은 기존 표시 규칙을 따른다.
export async function loadDiscoveryPanels(client:ApiClient,filters:Filters,meta:RoundMeta,signal:AbortSignal):Promise<Omit<DiscoveryResult,'ranking'>>{
 const checked=async(f:Filters,limit=20)=>{
  const data=await trends(client,f,meta.roundAt,signal,undefined,limit);
  if(data.roundAt!==meta.roundAt)throw new Error('회차 불일치');
  return data;
 };
 const live=meta.restricted?Promise.resolve(skipped<SurgeRow[]>()):settle(async()=>{
  const response=object(await client.json('/trends/live'+query({roundAt:meta.roundAt,category:filters.category,limit:5}),{signal}));
  const actual=round(response);
  if(actual.roundAt!==meta.roundAt||actual.restricted)throw new Error('회차 또는 정책 변경');
  return parseSurgeRows(response.items);
 });
 const showSpotlights=!meta.restricted&&!filters.q;
 const forecast=showSpotlights?settle(()=>checked({q:'',category:filters.category,period:'7d',sort:'forecast',state:''},3)):Promise.resolve(skipped<Trends>());
 const fresh=showSpotlights?settle(()=>checked({q:'',category:filters.category,period:'7d',sort:'first_seen',state:'EMERGING',discovery:true},3)):Promise.resolve(skipped<Trends>());
 const [liveResult,forecastResult,freshResult]=await Promise.all([live,forecast,fresh]);
 signal.throwIfAborted();
 return {live:liveResult,forecast:forecastResult,fresh:freshResult};
}

// Compatibility entry point: consumers that need an atomic complete snapshot.
export async function loadDiscovery(client:ApiClient,filters:Filters,meta:RoundMeta,signal:AbortSignal):Promise<DiscoveryResult>{
 const [ranking,panels]=await Promise.all([trends(client,filters,meta.roundAt,signal),loadDiscoveryPanels(client,filters,meta,signal)]);
 if(ranking.roundAt!==meta.roundAt)throw new Error('회차 불일치');
 signal.throwIfAborted();
 return {ranking,live:ranking.restricted?skipped():panels.live,forecast:ranking.restricted?skipped():panels.forecast,fresh:ranking.restricted?skipped():panels.fresh};
}
