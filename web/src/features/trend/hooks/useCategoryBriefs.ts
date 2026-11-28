import {useCallback,useMemo} from 'react';
import type {ApiClient} from '../../../shared/api/client';
import {useResource} from '../../../shared/hooks/useResource';
import {defaultFilters} from '../../../shared/routing/routes';
import {trends,type RoundMeta,type Trends} from '../api';
import type {Category} from '../categoryCatalog';

/** 분야별 대표 키워드와 전체 집계는 동일한 공개 회차의 서버 응답으로만 구성한다. */
export function useCategoryBriefs(client:ApiClient,catalog:Category[],snapshot:{meta:RoundMeta;revision:number}|null){
 const ids=useMemo(()=>catalog.filter(c=>c.inNav).map(c=>c.categoryId),[catalog]);
 const load=useCallback(async(signal:AbortSignal)=>{
  if(!snapshot||snapshot.meta.restricted)throw new Error('분야 지표를 조회할 수 없습니다.');
  const result:Record<string,Trends>={};
  for(let offset=0;offset<ids.length;offset+=4){
   signal.throwIfAborted();
   const batch=await Promise.all(ids.slice(offset,offset+4).map(async category=>{
    const data=await trends(client,{...defaultFilters,category},snapshot.meta.roundAt,signal,undefined,1);
    if(data.roundAt!==snapshot.meta.roundAt||data.restricted||JSON.stringify(data.platformStatus)!==JSON.stringify(snapshot.meta.platformStatus)||data.items.some(t=>t.category!==category))throw new Error('분야 조회 회차 또는 공개 조건이 변경되었습니다.');
    return {category,data};
   }));
   batch.forEach(({category,data})=>{result[category]=data;});
  }
  return result;
 },[client,ids,snapshot]);
 return useResource(JSON.stringify([ids,snapshot]),load,!!snapshot&&!snapshot.meta.restricted&&ids.length>0,{owner:client,namespace:'category-briefs',maxAgeMs:20000});
}
