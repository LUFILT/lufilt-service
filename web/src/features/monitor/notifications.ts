import {ApiClient,ApiError,object,text,list,query} from '../../shared/api/client';
import {numberOrNull} from '../../shared/api/client';
import {optionalText} from '../../shared/api/responseFields';
import {readSse} from '../../shared/api/sse';
import {retryAt} from '../../shared/api/errors';
export interface Notification {notificationId:string;kind:'TOPIC_STATE_CHANGED'|'TOPIC_SURGE';topicId:string;topicName:string;roundAt:string;createdAt:string;readAt:string|null;payload:{surgeRatio:number|null;fromState:string|null;toState:string|null}}
export function notification(raw:unknown):Notification{const v=object(raw);if(v.kind!=='TOPIC_STATE_CHANGED'&&v.kind!=='TOPIC_SURGE')throw new Error('알림 유형 계약 오류');const payload=object(v.payload);return {notificationId:text(v.notificationId),kind:v.kind,topicId:text(v.topicId),topicName:text(v.topicName),roundAt:text(v.roundAt),createdAt:text(v.createdAt),readAt:v.readAt==null?null:text(v.readAt),payload:{surgeRatio:numberOrNull(payload.surgeRatio),fromState:optionalText(payload.fromState),toState:optionalText(payload.toState)}};}
export async function notificationPage(client:ApiClient,signal?:AbortSignal,cursor?:string){const v=object(await client.json('/notifications'+query({limit:20,cursor}),{auth:true,signal}));if(typeof v.unreadCount!=='number'||!Number.isSafeInteger(v.unreadCount)||v.unreadCount<0)throw new Error('읽지 않은 알림 수 계약 오류');return {items:list(v.items).map(notification),nextCursor:v.nextCursor==null?null:text(v.nextCursor),meta:{unreadCount:v.unreadCount}};}
export async function markNotifications(client:ApiClient,ids:string[]|'all'){if(ids!=='all'&&(!ids.length||ids.length>100))throw new Error('알림 읽음 범위 오류');const r=await client.send('/notifications/read',{auth:true,method:'POST',body:ids==='all'?{all:true}:{notificationIds:ids}});if(r.status!==204)throw new Error('읽음 응답 계약 오류');}
export interface NotificationCallbacks {onNotification:(n:Notification)=>void;onReset:()=>void;onConnection:(state:'connecting'|'connected'|'reconnecting'|'stopped')=>void;}
function delay(ms:number,signal:AbortSignal){return new Promise<void>(resolve=>{if(signal.aborted)return resolve();const done=()=>{clearTimeout(t);signal.removeEventListener('abort',done);resolve();};const t=setTimeout(done,ms);signal.addEventListener('abort',done,{once:true});});}
// 연결 수명은 로그인 세션 및 브라우저 설정에 종속된다. 알림 ID와 SSE 커서는 별개다.
export async function streamNotifications(client:ApiClient,scope:number,signal:AbortSignal,callbacks:NotificationCallbacks,baseDelay=1000){
 let lastId:string|undefined;let failures=0;const seen=new Set<string>();const active=()=>!signal.aborted&&client.getSession().authenticated&&client.getSession().revision===scope;
 while(active()){
  callbacks.onConnection(failures?'reconnecting':'connecting');const connection=new AbortController();const combined=AbortSignal.any([signal,connection.signal]);let expired=false;let retry=0;let received=false;let idle:ReturnType<typeof setTimeout>|undefined;
  const activity=()=>{clearTimeout(idle);idle=setTimeout(()=>connection.abort(),75000);};
  try{const response=await client.send('/notifications/stream',{auth:true,stream:true,lastEventId:lastId,signal:combined});if(!active())break;callbacks.onConnection('connected');activity();
   await readSse(response,e=>{if(!active()||connection.signal.aborted||expired)return;if(e.event==='notification'){const n=notification(JSON.parse(e.data));if(!seen.has(n.notificationId)){seen.add(n.notificationId);if(seen.size>5000){const oldest=seen.values().next();if(!oldest.done)seen.delete(oldest.value);}callbacks.onNotification(n);}if(e.id!==undefined)lastId=e.id||undefined;received=true;}
    else if(e.event==='reset'){lastId=undefined;callbacks.onReset();received=true;connection.abort();}
    else if(e.event==='error'&&object(JSON.parse(e.data)).code==='TOKEN_EXPIRED'){expired=true;connection.abort();}
   },combined,activity);
  }catch(e){retry=retryAt(e);if(e instanceof ApiError&&[401,403].includes(e.status))break;}
  finally{clearTimeout(idle);connection.abort();}
  if(!active())break;
  if(expired){try{await client.refresh();}catch{break;}if(!active())break;}
  failures=received?1:Math.min(failures+1,6);callbacks.onConnection('reconnecting');await delay(Math.max(baseDelay*Math.pow(2,failures-1),retry-Date.now()),signal);
 }
 if(!signal.aborted&&client.getSession().revision===scope)callbacks.onConnection('stopped');
}
