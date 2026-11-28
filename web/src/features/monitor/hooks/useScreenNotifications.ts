import {useCallback,useEffect,useRef,useState} from 'react';
import type {ApiClient} from '../../../shared/api/client';
import {useCursorResource} from '../../../shared/hooks/useCursorResource';
import {notificationPage,streamNotifications,type Notification,type NotificationCallbacks} from '../notifications';
const identity=(n:Notification)=>n.notificationId;
export function useScreenNotifications(client:ApiClient,scope:number,authenticated:boolean,readOnly:boolean,restricted:boolean){
 const [enabled,setEnabled]=useState(()=>{try{return localStorage.getItem('lufilt.screenAlerts')!=='false';}catch{return true;}});
 const [state,setState]=useState<Parameters<NotificationCallbacks['onConnection']>[0]>('stopped'),[revision,setRevision]=useState(0),[toast,setToast]=useState<{scope:number;notification:Notification}|null>(null);const restrictedRef=useRef(restricted);restrictedRef.current=restricted;
 const refresh=useCallback(()=>setRevision(n=>n+1),[]);
 const load=useCallback((signal:AbortSignal,cursor?:string)=>notificationPage(client,signal,cursor),[client]);const page=useCursorResource(JSON.stringify([scope,revision]),load,identity,authenticated);
 const toggle=(value:boolean)=>{setEnabled(value);try{localStorage.setItem('lufilt.screenAlerts',String(value));}catch{/* 현재 브라우저 상태만 유지 */}};
 useEffect(()=>{setToast(null);setState('stopped');if(!authenticated||!enabled||readOnly)return;const c=new AbortController();void streamNotifications(client,scope,c.signal,{onConnection:setState,onReset:()=>{setToast(null);refresh();},onNotification:n=>{refresh();if(!restrictedRef.current)setToast({scope,notification:n});}});return()=>c.abort();},[client,scope,authenticated,enabled,readOnly,refresh]);
 useEffect(()=>{if(restricted||!enabled||!authenticated)setToast(null);},[restricted,enabled,authenticated]);
 useEffect(()=>{if(!toast)return;const t=setTimeout(()=>setToast(null),7000);return()=>clearTimeout(t);},[toast]);
 return {enabled,toggle,state,revision,refresh,page,toast:authenticated&&enabled&&!restricted&&toast?.scope===scope?toast.notification:null,dismiss:()=>setToast(null)};
}
export type ScreenNotifications=ReturnType<typeof useScreenNotifications>;
