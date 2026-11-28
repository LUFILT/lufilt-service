import {useCallback} from 'react';
import {ApiClient,object,list,text} from '../api/client';
import {useResource} from './useResource';
import {useCursorResource} from './useCursorResource';
export function useApiResource(client:ApiClient,path:string,scope:number,auth=true,workspace=true){const load=useCallback((signal:AbortSignal)=>client.json(path,{auth,workspace:auth&&workspace,signal}),[client,path,auth,workspace]);return useResource(JSON.stringify([scope,path,auth,workspace]),load);}
export function useApiObject(client:ApiClient,path:string,scope:number,auth=true,workspace=true,revision=0){const load=useCallback(async(signal:AbortSignal)=>object(await client.json(path,{auth,workspace:auth&&workspace,signal})),[client,path,auth,workspace]);return useResource(JSON.stringify([scope,path,auth,workspace,revision]),load);}
export function sanitizeRows(result:Record<string,unknown>,field='items'){return list(result[field]).map(raw=>{const row=object(raw);if(result.restricted===true&&row.topic&&typeof row.topic==='object'){const t=object(row.topic);return {...row,topic:{topicId:t.topicId,name:t.name,category:t.category,state:null},state:null,toState:null};}return row;});}
export function useApiItems(client:ApiClient,path:string,scope:number,auth=true,workspace=true,field='items'){const load=useCallback(async(signal:AbortSignal)=>sanitizeRows(object(await client.json(path,{auth,workspace:auth&&workspace,signal})),field),[client,path,auth,workspace,field]);return useResource(JSON.stringify([scope,path,auth,workspace,field]),load);}
export function useApiPages(client:ApiClient,path:string,scope:number,identity:(r:Record<string,unknown>)=>string,auth=true,workspace=true,revision=0){const load=useCallback(async(signal:AbortSignal,cursor?:string)=>{const url=cursor?path+(path.includes('?')?'&':'?')+'cursor='+encodeURIComponent(cursor):path;const r=object(await client.json(url,{auth,workspace:auth&&workspace,signal}));return {items:sanitizeRows(r),nextCursor:r.nextCursor==null?null:text(r.nextCursor),meta:r};},[client,path,auth,workspace]);return useCursorResource(JSON.stringify([scope,path,auth,workspace,revision]),load,identity,true,(a,b)=>a.roundAt===b.roundAt&&a.restricted===b.restricted);}

/** 특정 API 응답은 조회 경계에서 DTO로 변환한다. */
export function useParsedApi<T>(client:ApiClient,path:string,scope:number,parse:(value:unknown)=>T,workspace=true,revision=0,auth=true){
 const load=useCallback(async(signal:AbortSignal)=>parse(await client.json(path,{auth,workspace:auth&&workspace,signal})),[client,path,parse,workspace,auth]);
 return useResource(JSON.stringify([scope,path,workspace,revision,auth]),load);
}

/** 페이지 DTO를 경계에서 변환하고 기존 커서 복구 정책을 재사용한다. */
export function useParsedPages<T, M>(client: ApiClient, path: string, scope: number,
    parse: (value: unknown) => import('./cursorPage').CursorPage<T, M>, identity: (value: T) => string,
    options: { workspace?: boolean; revision?: number; enabled?: boolean; compatible?: (a: M, b: M) => boolean } = {}) {
    const { workspace = true, revision = 0, enabled = true, compatible } = options;
    const load = useCallback(async (signal: AbortSignal, cursor?: string) => {
        const url = cursor ? path + (path.includes('?') ? '&' : '?') + 'cursor=' + encodeURIComponent(cursor) : path;
        return parse(await client.json(url, { auth: true, workspace, signal }));
    }, [client, path, workspace, parse]);
    return useCursorResource(JSON.stringify([scope, path, workspace, revision]), load, identity, enabled, compatible);
}
