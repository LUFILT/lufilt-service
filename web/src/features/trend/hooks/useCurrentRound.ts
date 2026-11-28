import {useEffect,useRef,useState} from 'react';
import {ApiClient} from '../../../shared/api/client';
import {describeError,retryAt} from '../../../shared/api/errors';
import {clearQueryCache} from '../../../shared/hooks/queryCache';
import {current,type RoundMeta} from '../api';
export function useCurrentRound(client:ApiClient){
 const [snapshot,setSnapshot]=useState<{meta:RoundMeta;revision:number}|null>(null),[error,setError]=useState(''),[revision,setRevision]=useState(0),[until,setUntil]=useState(0);
 const seq=useRef(0);
 const last=useRef<{meta:RoundMeta;revision:number}|null>(null);
 // 별도 서버 이벤트를 가정하지 않는다. 실제 정책 제한 응답 수신 즉시 공개 캐시를 폐기한다.
 useEffect(()=>client.subscribeSourceRestriction(()=>{
  const previous=last.current;
  if(!previous||previous.meta.restricted)return;
  clearQueryCache(client);
  last.current={meta:{...previous.meta,restricted:true},revision:++seq.current};
  setSnapshot(last.current);
 }),[client]);
 useEffect(()=>{const c=new AbortController();let timer:number|undefined;
  const check=async()=>{let delay=60000;const startRevision=seq.current;try{const meta=await current(client,c.signal);if(!c.signal.aborted&&startRevision===seq.current){// 동일한 공개 회차·정책·수집 상태의 폴링은 화면을 무효화하지 않는다.
 const previous=last.current;
 const signature=(m:RoundMeta)=>JSON.stringify([m.roundAt,m.publishedAt,m.degraded,m.transitionsHeld,m.restricted,Object.entries(m.platformStatus).sort(([a],[b])=>a.localeCompare(b))]);
 if(!previous||signature(previous.meta)!==signature(meta)){clearQueryCache(client);last.current={meta,revision:++seq.current};setSnapshot(last.current);}setError('');setUntil(0);}}catch(e){if(!c.signal.aborted){const t=retryAt(e);setUntil(t);clearQueryCache(client);last.current=null;setSnapshot(null);setError(describeError(e));delay=Math.max(delay,t-Date.now());}}finally{if(!c.signal.aborted)timer=window.setTimeout(check,Math.min(delay,2147483647));}};
  void check();return()=>{c.abort();if(timer!==undefined)clearTimeout(timer);};
 },[client,revision]);
 return {snapshot,error,until,retry:()=>{if(Date.now()>=until)setRevision(v=>v+1);}};
}
