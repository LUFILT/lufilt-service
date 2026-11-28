import {Skeleton} from './Skeleton';
import { Button } from './Button';
import {useEffect,useState,type ReactNode} from 'react';
export function AsyncState({loading,error,empty,onRetry,retryAt=0,children,placeholder}:{loading?:boolean;error?:string;empty?:boolean;onRetry?:()=>void;retryAt?:number;children?:ReactNode;placeholder?:ReactNode}){
 const [now,setNow]=useState(Date.now);useEffect(()=>{const current=Date.now();setNow(current);if(retryAt<=current)return;const timer=window.setInterval(()=>{const time=Date.now();setNow(time);if(time>=retryAt)window.clearInterval(timer);},1000);return()=>window.clearInterval(timer);},[retryAt]);
 if(error)return <section className="api-state" role="alert"><b>데이터를 불러오지 못했습니다.</b><p>{error}</p>{onRetry&&<Button type="button" disabled={retryAt>now} onClick={onRetry}>{retryAt>now?`${Math.ceil((retryAt-now)/1000)}초 후 다시 시도`:'다시 시도'}</Button>}</section>;
 if(loading)return <Skeleton>{placeholder}</Skeleton>;
 if(empty)return <section className="empty">표시할 데이터가 없습니다.</section>;
 return <>{children}</>;
}

