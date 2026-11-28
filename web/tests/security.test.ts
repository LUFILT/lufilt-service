import {describe,expect,it} from 'vitest';
import {ApiClient,apiRequestUrl,query} from '../src/shared/api/client';
import {MAX_SSE_EVENT_LENGTH,SseParser,readSse} from '../src/shared/api/sse';
import {fetchQuery,readQuery} from '../src/shared/hooks/queryCache';
const origin='https://api.example.invalid';

describe('Phase 56 — HTTP와 스트림 신뢰 경계',()=>{
 it('API prefix 밖으로 정규화되는 경로와 fragment를 차단한다',()=>{
  for(const path of ['/../auth/refresh','/topics/%2e%2e/%2e%2e/admin','/topics/%2fsecret','/topics/%252e','/topics/abc#fragment','//other.invalid','/topics/abc\\def','/topics/abc\n'])expect(()=>apiRequestUrl(origin,path)).toThrow();
  expect(apiRequestUrl(origin,'/topics/search'+query({q:'한글 & # /'})).searchParams.get('q')).toBe('한글 & # /');
 });
 it('인증 요청과 변경 요청은 redirect 금지, 공개 GET 병합은 기존 정책 유지',async()=>{
  const seen:RequestInit[]=[];const client=new ApiClient(origin,async(_url,init)=>{seen.push(init);return new Response('{}');});
  client.setSession('access','workspace');await client.json('/me',{auth:true});await client.json('/auth/login',{method:'POST',body:{}});await client.json('/topics/example');await client.json('/playback-reports',{method:'POST',body:{}});
  expect(seen.map(v=>v.redirect)).toEqual(['error','error','follow','error']);expect(seen.map(v=>v.credentials)).toEqual(['omit','include','omit','omit']);
  expect(seen.slice(0,2).map(v=>v.cache)).toEqual(['no-store','no-store']);expect(new Headers(seen[2].headers).has('Authorization')).toBe(false);
 });
 it('취소된 요청을 전송하지 않고 늦은 공개 응답도 반환하지 않는다',async()=>{
  const controller=new AbortController();let finish:(response:Response)=>void=()=>{};let calls=0;
  const client=new ApiClient(origin,()=>{calls++;return new Promise<Response>(resolve=>{finish=resolve;});});
  const request=client.json('/trends',{signal:controller.signal});controller.abort();finish(new Response('{}'));await expect(request).rejects.toThrow();await expect(client.json('/trends',{signal:controller.signal})).rejects.toThrow();expect(calls).toBe(1);
 });
 it('SSE CRLF 분할, 다중 data, 여러 이벤트와 id를 유지한다',()=>{
  const parser=new SseParser();expect(parser.push('id: 1\r')).toEqual([]);expect(parser.push('\nevent: update\r\ndata: 한')).toEqual([]);expect(parser.push('글\r\ndata: 둘\r\n\r\ndata: next\n\n')).toEqual([{event:'update',data:'한글\n둘',id:'1'},{event:'message',data:'next',id:'1'}]);
 });
 it('과도한 미완성 줄과 누적 이벤트는 거부하고 정상 장기 스트림은 허용한다',()=>{
  expect(()=>new SseParser().push('x'.repeat(MAX_SSE_EVENT_LENGTH+1))).toThrow();
  const parser=new SseParser();parser.push('data: '+'x'.repeat(MAX_SSE_EVENT_LENGTH/2)+'\n');expect(()=>parser.push('data: '+'x'.repeat(MAX_SSE_EVENT_LENGTH/2)+'\n')).toThrow();
  const good=new SseParser();for(let i=0;i<100;i++)expect(good.push('data: '+ 'x'.repeat(12000)+'\n\n')).toHaveLength(1);
 });
 it('동일 청크의 첫 이벤트에서 취소하면 후속 이벤트는 전달하지 않는다',async()=>{
  const c=new AbortController(),seen:string[]=[];const stream=new Response('data: one\n\ndata: two\n\n',{headers:{'Content-Type':'text/event-stream; charset=utf-8'}});
  await readSse(stream,event=>{seen.push(event.data);c.abort();},c.signal);expect(seen).toEqual(['one']);
  await expect(readSse(new Response('bad',{headers:{'Content-Type':'text/event-stream-other'}}),()=>{})).rejects.toThrow();
 });
 it('TTL 0인 조회 응답은 캐시에 남기지 않는다',async()=>{
  const policy={owner:{},namespace:'test',maxAgeMs:0};expect(await fetchQuery(policy,'one',async()=>1,new AbortController().signal)).toBe(1);expect(readQuery(policy,'one')).toBeUndefined();
 });
});
