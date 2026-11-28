import {afterEach,describe,expect,it,vi} from 'vitest';
import {ApiClient,ApiError} from '../src/shared/api/client';
import {createPreviewClient} from '../src/dev/createPreviewClient';
import {current,trends,detail} from '../src/features/trend/api';
import {defaultFilters} from '../src/shared/routing/routes';
import {refundableOrders} from '../src/features/billing/withdrawal';
afterEach(()=>vi.unstubAllGlobals());
const signal=()=>new AbortController().signal;
describe('시연·운영 공통 API 경계',()=>{
 it('같은 조회 함수로 시연 회차, 21개 주제 및 상세를 읽는다',async()=>{
  const network=vi.fn(()=>Promise.reject(new Error('unexpected network')));vi.stubGlobal('fetch',network);
  const {client}=createPreviewClient();const round=await current(client,signal());
  const first=await trends(client,defaultFilters,round.roundAt,signal());expect(first.items).toHaveLength(20);expect(first.summary.topicCount).toBe(21);
  if(!first.nextCursor)throw new Error('시연 커서 누락');
  const next=await trends(client,defaultFilters,round.roundAt,signal(),first.nextCursor);expect(next.items).toHaveLength(1);expect(next.nextCursor).toBeNull();
  const t=await detail(client,first.items[0].topicId,round.roundAt,false,signal());expect(t.topicId).toBe(first.items[0].topicId);
  await expect(trends(client,{...defaultFilters,q:'PDRN'},round.roundAt,signal(),first.nextCursor)).rejects.toMatchObject({code:'CURSOR_MISMATCH'});
  expect(network).not.toHaveBeenCalled();
 });
 it('시연 로그인은 인스턴스에 격리되고 변경 요청을 차단한다',async()=>{
  const a=createPreviewClient(),b=createPreviewClient();a.login();expect(a.client.getSession().authenticated).toBe(true);expect(b.client.getSession().authenticated).toBe(false);
  await expect(a.client.json('/me',{auth:true})).resolves.toMatchObject({email:'demo@local.invalid'});await expect(refundableOrders(a.client,signal())).resolves.toEqual([]);
  for(const [path,method] of [['/me','DELETE'],['/billing/orders','POST'],['/ai/scripts','POST']] as const)await expect(a.client.json(path,{method,auth:true})).rejects.toMatchObject({code:'PREVIEW_READ_ONLY'});
  await a.client.logout();expect(a.client.getSession().authenticated).toBe(false);await expect(a.client.refresh()).rejects.toBeInstanceOf(ApiError);
 });
 it('운영 기본 transport는 실제 설정 origin에만 요청하고 시연으로 폴백하지 않는다',async()=>{
  const network=vi.fn(async()=>{throw new Error('network down');});vi.stubGlobal('fetch',network);
  const client=new ApiClient('https://api.example.invalid');await expect(current(client,signal())).rejects.toThrow('network down');
  expect(network).toHaveBeenCalledTimes(1);expect(network.mock.calls[0]).toBeDefined();
 });
 it('알 수 없는 시연 경로는 명시적 오류를 반환한다',async()=>{const {client,login}=createPreviewClient();login();await expect(client.json('/not-supported',{auth:true})).rejects.toMatchObject({code:'PREVIEW_UNSUPPORTED'});});
});
