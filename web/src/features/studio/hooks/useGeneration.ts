import {useWallet,useBillingProducts} from '../../billing/hooks';
import {featureCost} from '../../billing/billingDto';
import {useEffect,useRef,useState} from 'react';
import {ApiClient,ApiError,object,text} from '../../../shared/api/client';
import {describeError,retryAt} from '../../../shared/api/errors';
import {generate,cancelRequest,type GenerationCommand} from '../api';
import {generationHistory,recoverGeneration,parseGeneration,running,uncertain,type GenerationResult} from '../generation';
// 명령 원문은 메모리에만 유지한다. 브라우저 새로고침 이후에는 서버 생성 기록으로 복구한다.
const pending=new WeakMap<ApiClient,Map<string,GenerationCommand>>();
function registerPending(client:ApiClient,store:Map<string,GenerationCommand>){if(pending.has(client))return;pending.set(client,store);let revision=client.getSession().revision;client.subscribe(()=>{const next=client.getSession().revision;if(next!==revision){revision=next;store.clear();}});}
export function useGeneration(client:ApiClient,scope:number,projectId:string,readOnly:boolean){
 const key=`${scope}:${projectId}`;const [commands]=useState(()=>pending.get(client)??new Map<string,GenerationCommand>());
 const wallet=useWallet(client,scope);const products=useBillingProducts(client);
 const cost=(feature:string)=>featureCost(products.data,feature);
 const available=wallet.data?.available??null;
 const [history,setHistory]=useState<GenerationResult[]>([]),[result,setResult]=useState<GenerationResult|null>(null),[requestId,setRequestId]=useState(''),[busy,setBusy]=useState(false),[loading,setLoading]=useState(true),[historyReady,setHistoryReady]=useState(false),[error,setError]=useState(''),[delta,setDelta]=useState(''),[progress,setProgress]=useState(0),[reserved,setReserved]=useState<number|null>(null),[retryUntil,setRetryUntil]=useState(0),[unknown,setUnknown]=useState(commands.has(key)),[cancelBusy,setCancelBusy]=useState(false),[freshScript,setFreshScript]=useState('');
 const candidateNos=useRef(new Set<number>());const controller=useRef<AbortController|null>(null),idRef=useRef(''),cancelLock=useRef(false),mounted=useRef(false),launchLock=useRef(false);
 const active=()=>mounted.current&&client.getSession().revision===scope;
 const rememberId=(id:string)=>{idRef.current=id;if(active())setRequestId(id);};
 const show=(v:GenerationResult)=>{if(active()){setResult(v);rememberId(v.requestId);setReserved(v.reservedCredits);setProgress(v.completedCount);}};
 const reload=async(signal:AbortSignal)=>{const items=await generationHistory(client,projectId,signal);if(active()&&!signal.aborted){setHistory(items);setHistoryReady(true);}return items;};
 const finish=async(id:string,c:AbortController,applyFresh:boolean)=>{const final=await recoverGeneration(client,projectId,id,c.signal,show);if(!active()||c.signal.aborted)return;commands.delete(key);setUnknown(false);wallet.retry();if(applyFresh&&final.feature==='SCRIPT'&&final.status==='SUCCEEDED'&&final.result.script)setFreshScript(final.requestId);await reload(c.signal);};
 const fail=(e:unknown)=>{if(active()){setError(describeError(e));setRetryUntil(retryAt(e));}};
 const execute=async(command?:GenerationCommand,id?:string)=>{if((readOnly&&!!command)||launchLock.current||cancelLock.current||!active()||retryUntil>Date.now())return;launchLock.current=true;const c=new AbortController();controller.current=c;setBusy(true);setError('');setDelta('');candidateNos.current.clear();setProgress(0);setReserved(null);setResult(null);setFreshScript('');rememberId(id??'');
  try{if(command){commands.set(key,command);setUnknown(false);try{const returned=await generate(client,command,event=>{if(!active()||c.signal.aborted)return;if(!['reserved','candidate','delta','done','error'].includes(event.event))return;const data=object(JSON.parse(event.data));if(event.event==='reserved'){rememberId(text(data.requestId));setReserved(typeof data.reservedCredits==='number'?data.reservedCredits:null);}else if(event.event==='candidate'){if(typeof data.no==='number'&&[1,2,3].includes(data.no)){candidateNos.current.add(data.no);setProgress(candidateNos.current.size);}}else if(event.event==='delta'&&typeof data.text==='string'){const deltaText=data.text;setDelta(v=>(v+deltaText).slice(0,5000));}else if(event.event==='done'&&typeof data.requestId==='string')rememberId(data.requestId);},c.signal);if(returned)rememberId(returned);}catch(e){if(c.signal.aborted)throw e;if(!idRef.current){if(!uncertain(e)){commands.delete(key);setUnknown(false);if(e instanceof ApiError&&e.code==='GENERATION_IN_PROGRESS')setHistoryReady(false);}else setUnknown(true);throw e;}}}
   if(!idRef.current){setUnknown(true);throw new Error('요청 ID 미확인');}commands.delete(key);setUnknown(false);await finish(idRef.current,c,!!command);
  }catch(e){if(!c.signal.aborted)fail(e);}finally{if(controller.current===c){controller.current=null;launchLock.current=false;if(active())setBusy(false);}}
 };
 const refresh=async()=>{if(launchLock.current||!active())return;wallet.retry();products.retry();setLoading(true);setError('');const c=new AbortController();controller.current=c;launchLock.current=true;let recover='';try{const rows=await reload(c.signal);const current=rows.find(x=>running(x.status));if(current&&!commands.has(key)){recover=current.requestId;}else if(idRef.current&&!commands.has(key))recover=idRef.current;else if(!commands.has(key))recover=rows.find(x=>x.feature==='CONTENT_IDEA')?.requestId??rows[0]?.requestId??'';}catch(e){if(!c.signal.aborted)fail(e);}finally{if(controller.current===c){controller.current=null;launchLock.current=false;if(active())setLoading(false);}}if(recover&&!c.signal.aborted&&active())void execute(undefined,recover);};
 // 초기 이력 복원은 세션·프로젝트 변경에만 종속된다. 최신 명령을 별도 동기화해 가격 조회 등의 변경으로 복원 요청이 반복되지 않게 한다.
 const refreshRef=useRef(refresh);
 useEffect(()=>{refreshRef.current=refresh;});
 useEffect(()=>{registerPending(client,commands);mounted.current=true;void refreshRef.current();return()=>{mounted.current=false;controller.current?.abort();controller.current=null;launchLock.current=false;};},[client,scope,projectId,commands]);
 useEffect(()=>{if(!retryUntil)return;const t=setTimeout(()=>setRetryUntil(0),Math.max(0,retryUntil-Date.now()));return()=>clearTimeout(t);},[retryUntil]);
 const cancel=async()=>{if(readOnly||cancelLock.current||!idRef.current||!active())return;cancelLock.current=true;setCancelBusy(true);setError('');const id=idRef.current;try{const v=parseGeneration(await cancelRequest(client,id),projectId,id);if(!active())return;show(v);if(!running(v.status)){controller.current?.abort();const c=new AbortController();controller.current=c;launchLock.current=true;setBusy(true);commands.delete(key);setUnknown(false);try{await finish(id,c,false);}finally{if(controller.current===c){controller.current=null;launchLock.current=false;if(active())setBusy(false);}}}}catch(e){fail(e);}finally{cancelLock.current=false;if(active())setCancelBusy(false);}};
 const unresolved=!!requestId&&(!result||running(result.status));const blocked=busy||loading||!historyReady||cancelBusy||retryUntil>Date.now()||unknown||unresolved;
 return {history,result,requestId,busy,loading,error,delta,progress,reserved,unknown,cancelBusy,freshScript,blocked,unresolved,available,cost,pricingReady:wallet.status==='success'&&products.status==='success',start:(command:GenerationCommand)=>{if(!blocked)void execute(command);},recover:(id:string)=>{if(!unknown&&(!unresolved||id===requestId))void execute(undefined,id);},refresh:()=>void refresh(),retrySame:()=>{const command=commands.get(key);if(command)void execute(command);},cancel};
}
