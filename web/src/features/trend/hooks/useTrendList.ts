import {useCallback,useEffect,useMemo,useRef,useState} from 'react';
import {ApiClient,ApiError} from '../../../shared/api/client';
import {cursorRecovery,cursorNotice} from '../../../shared/api/cursorRecovery';
import {describeError,retryAt} from '../../../shared/api/errors';
import {useResource} from '../../../shared/hooks/useResource';
import {trends,type Filters,type RoundMeta,type Trends} from '../api';
import {loadDiscoveryPanels} from '../discovery';
import {loadRanking} from '../categoryOverview';
export function useTrendList(client:ApiClient,filters:Filters,snapshot:{meta:RoundMeta;revision:number}|null, navIds?:readonly string[],onExpired?:()=>void){
 const {q,category,period,sort,state,discovery}=filters;
 const conditions=useMemo<Filters>(()=>({q,category,period,sort,state,discovery}),[q,category,period,sort,state,discovery]);
 const key=JSON.stringify([conditions,snapshot,navIds]);
 const loader=useCallback((signal:AbortSignal)=>{if(!snapshot)throw new Error('공개 회차가 없습니다.');return loadRanking(client,conditions,snapshot.meta,signal,navIds);},[client,conditions,snapshot,navIds]);
 const first=useResource(key,loader,!!snapshot,{owner:client,namespace:'discovery',maxAgeMs:20000});
 // Spotlight inputs do not depend on ranking period, state, or sort.
 // 검색어 내용이 아니라 검색 여부만 보조 패널의 조회 조건에 반영한다.
 const isSearching = Boolean(q);
 const panelFilters = useMemo<Filters>(() => ({
  q: isSearching ? 'search' : '', category, period: '7d', sort: 'forecast', state: '',
 }), [isSearching, category]);
 const panelKey=JSON.stringify([panelFilters,snapshot]);
 const panelLoad=useCallback((signal:AbortSignal)=>{if(!snapshot)throw new Error('공개 회차가 없습니다.');return loadDiscoveryPanels(client,panelFilters,snapshot.meta,signal);},[client,panelFilters,snapshot]);
 const panelResource=useResource(panelKey,panelLoad,!!snapshot,{owner:client,namespace:'discovery-panels',maxAgeMs:20000});
 const ranking=first.data;
 // Initial/category result is atomic; later ranking-only filters keep the authorized panel DOM mounted.
 const [committed,setCommitted]=useState<{key:string;restricted:boolean}|null>(null);
 if(ranking&&panelResource.data&&(committed?.key!==panelKey||committed.restricted!==ranking.restricted))setCommitted({key:panelKey,restricted:ranking.restricted});
 const panelsReady=!!panelResource.data&&(!!ranking||committed?.key===panelKey);
 const panelsRestricted=first.status==='error'||(ranking?.restricted??(committed?.key===panelKey?committed.restricted:true));
 const retryPanels=()=>panelResource.retry();
 const [notice,setNotice]=useState<{key:string;message:string}|null>(null);
 const [extra,setExtra]=useState<{first:Trends;value:Trends}|null>(null);
 const [pageError,setPageError]=useState<{first:Trends;message:string;until:number}|null>(null);
 const [loadingPage,setLoadingPage]=useState<Trends|null>(null);
 const pending=useRef<{first:Trends;controller:AbortController}|null>(null);
 useEffect(()=>()=>{pending.current?.controller.abort();pending.current=null;},[key,ranking]);
 const value=extra&&extra.first===ranking?extra.value:ranking;
 const failure=pageError&&pageError.first===ranking?pageError:null;
 async function more(){
  if(!value?.nextCursor||pending.current||!ranking||(failure&&Date.now()<failure.until))return;
  const c=new AbortController();pending.current={first:ranking,controller:c};setLoadingPage(ranking);setPageError(null);setNotice(null);
  try{const next=await trends(client,conditions,value.roundAt,c.signal,value.nextCursor);if(c.signal.aborted)return;
   if(next.restricted&&!value.restricted){setExtra(null);first.fail(new ApiError(403,'SOURCE_RESTRICTED','공개 제한'));return;}
   if(next.roundAt!==value.roundAt||next.restricted!==value.restricted){setExtra(null);first.retry();return;}
   if(next.nextCursor===value.nextCursor)throw new ApiError(400,'CURSOR_MISMATCH','커서 반복');
   const ids=new Set(value.items.map(t=>t.topicId));setExtra({first:ranking,value:{...value,items:[...value.items,...next.items.filter(t=>{if(ids.has(t.topicId))return false;ids.add(t.topicId);return true;})],nextCursor:next.nextCursor}});
  }catch(e){if(!c.signal.aborted){const action=cursorRecovery(e);if(action==='restricted'){setExtra(null);first.fail(e);}else if(action==='restart'||action==='latest'){setExtra(null);setNotice({key:JSON.stringify(conditions),message:cursorNotice(action)});first.retry();if(action==='latest')onExpired?.();}else setPageError({first:ranking,message:describeError(e),until:retryAt(e)});}}
  finally{if(pending.current?.controller===c){pending.current=null;setLoadingPage(null);}}
 }
 return {...first,data:value,panels:panelResource.data,panelsReady,panelsRestricted,panelError:panelResource.error,panelRetryAt:panelResource.retryAt,retryPanels,more,busy:!!ranking&&loadingPage===ranking,pageError:failure,notice:notice?.key===JSON.stringify(conditions)?notice.message:undefined};
}
