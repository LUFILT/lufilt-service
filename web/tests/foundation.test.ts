import {afterEach,describe,expect,it,vi} from 'vitest';
import {ApiClient,ApiError} from '../src/shared/api/client';
import {retryAt} from '../src/shared/api/errors';
import {parseRoute,routeHref,parseFilters} from '../src/shared/routing/routes';
const origin='https://api.example.invalid';
const round='2026-11-26T14:15:00+09:00';
const topicId='01a1cd33-8133-7798-8207-149471e273a8';
const json=(body:unknown,status=200)=>new Response(JSON.stringify(body),{status,headers:{'Content-Type':'application/json'}});
afterEach(()=>vi.unstubAllGlobals());
describe('프론트엔드 공통 계약',()=>{
 it('URL 검색 조건을 검증하고 상세 회차를 보존한다',()=>{const f=parseFilters(new URLSearchParams('period=30d&category=bad&sort=bad&state=DORMANT&q=hello'));expect(f).toMatchObject({period:'7d',category:'',sort:'forecast',state:'',q:'hello'});const path=routeHref({page:'detail',filters:f,topicId,roundAt:round});const u=new URL(path,origin);expect(parseRoute(u.pathname,u.search)).toMatchObject({page:'detail',topicId,roundAt:round});expect(parseRoute('/topics/not-a-uuid',u.search).page).toBe('not-found');});
 it('Retry-After 초·HTTP-date를 존중한다',()=>{expect(retryAt(new ApiError(429,'RATE_LIMIT','limit','5'),1000)).toBe(6000);expect(retryAt(new ApiError(503,'DB_BUSY','busy','Thu, 01 Jan 1970 00:00:10 GMT'),1000)).toBe(10000);});
 it('동시 GET의 만료 응답은 갱신 한 번으로 복구한다',async()=>{const client=new ApiClient(origin);client.setSession('old');let refreshes=0;vi.stubGlobal('fetch',vi.fn(async(url:string,init:RequestInit)=>{if(url.endsWith('/auth/refresh')){refreshes++;return json({accessToken:'new'});}const token=new Headers(init.headers).get('Authorization');return token==='Bearer old'?json({code:'TOKEN_EXPIRED'},401):json({ok:true});}));await expect(Promise.all([client.json('/me',{auth:true}),client.json('/me',{auth:true})])).resolves.toEqual([{ok:true},{ok:true}]);expect(refreshes).toBe(1);});
 it('로그아웃 중 늦은 토큰 갱신은 세션을 복원하지 못한다',async()=>{const client=new ApiClient(origin);client.setSession('old');let finish:(value:Response)=>void=()=>{};vi.stubGlobal('fetch',vi.fn((url:string)=>url.endsWith('/auth/refresh')?new Promise<Response>(r=>{finish=r;}):Promise.resolve(new Response(null,{status:204}))));const pending=client.refresh().catch(()=>{});const logout=client.logout();expect(client.getSession().authenticated).toBe(false);finish(json({accessToken:'late'}));await Promise.all([pending,logout]);expect(client.getSession().authenticated).toBe(false);});
 it('워크스페이스 전환은 이전 세션 조회를 폐기한다',async()=>{const client=new ApiClient(origin);client.setSession('old','workspace-a');let finish:(value:Response)=>void=()=>{};vi.stubGlobal('fetch',vi.fn((_url:string,init:RequestInit)=>{expect(new Headers(init.headers).get('X-Workspace-Id')).toBe('workspace-a');return new Promise<Response>(r=>{finish=r;});}));const request=client.json('/projects',{auth:true,workspace:true});client.setWorkspace('workspace-b');finish(json({items:[{title:'previous'}]}));await expect(request).rejects.toThrow();expect(client.getSession().workspaceId).toBe('workspace-b');});
 it('생성 POST는 자동으로 재전송하지 않는다',async()=>{const client=new ApiClient(origin);client.setSession('old');const fetch=vi.fn(async()=>json({code:'TOKEN_EXPIRED'},401));vi.stubGlobal('fetch',fetch);await expect(client.json('/ai/scripts',{auth:true,method:'POST',idempotencyKey:'test',body:{}})).rejects.toBeInstanceOf(ApiError);expect(fetch).toHaveBeenCalledTimes(1);});
});
