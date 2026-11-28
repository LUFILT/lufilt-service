import {useCallback,useEffect,useRef,useState} from 'react';
import {ApiClient} from '../../../shared/api/client';
import {describeError,retryAt} from '../../../shared/api/errors';
import {useResource} from '../../../shared/hooks/useResource';
import {watchIds,addWatch,removeWatch} from '../api';
export interface WatchControl {ids:string[];ready:boolean;busy:boolean;error:string;toggle:(id:string)=>void;retry:()=>void;readOnly:boolean}
export function useWatchlist(client:ApiClient,authenticated:boolean,scope:number,readOnly:boolean,onLogin:()=>void):WatchControl{
 const load=useCallback((signal:AbortSignal)=>watchIds(client,signal),[client]);const result=useResource(String(scope),load,authenticated);const pending=useRef<number|null>(null);const [mutation,setMutation]=useState<{scope:number;busy:boolean;error:string;until:number}|null>(null);
 const state=mutation?.scope===scope?mutation:null;const until=state?.until??0;
 useEffect(()=>{if(until<=Date.now())return;const t=window.setTimeout(()=>setMutation(old=>old?.scope===scope?{...old,until:0}:old),Math.min(until-Date.now(),2147483647));return()=>window.clearTimeout(t);},[scope,until]);const ready=authenticated&&result.status==='success';const ids=ready?result.data??[]:[];
 const toggle=async(id:string)=>{if(!authenticated){onLogin();return;}if(readOnly||!ready||pending.current===scope||state?.until&&state.until>Date.now())return;pending.current=scope;setMutation({scope,busy:true,error:'',until:0});try{if(ids.includes(id))await removeWatch(client,id);else await addWatch(client,[id]);if(client.getSession().revision===scope){result.retry();setMutation({scope,busy:false,error:'',until:0});}}catch(e){if(client.getSession().revision===scope)setMutation({scope,busy:false,error:describeError(e),until:retryAt(e)});}finally{if(pending.current===scope)pending.current=null;}};
 return {ids,ready:!authenticated||ready,busy:!!state?.busy||!!state?.until&&state.until>Date.now(),error:state?.error||result.error||'',toggle:id=>void toggle(id),retry:result.retry,readOnly:authenticated&&readOnly};
}
