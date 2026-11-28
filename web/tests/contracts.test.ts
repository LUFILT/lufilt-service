import { describe, expect, it } from 'vitest';
import { SseParser } from '../src/shared/api/sse';
import { query, numberOrNull } from '../src/shared/api/client';
import { item } from '../src/features/trend/api';
describe('설계 계약',()=>{
  it('SSE 분할 수신, heartbeat, 여러 data 줄',()=>{const p=new SseParser();expect(p.push(':heartbeat\r\nid: 1795670100-17\r')).toEqual([]);expect(p.push('\nevent: notification\r\ndata: {"a":1}\r\ndata: next\r\n\r\n')).toEqual([{id:'1795670100-17',event:'notification',data:'{"a":1}\nnext'}]);});
  it('쿼리의 회차와 커서 보존',()=>{const p=new URLSearchParams(query({roundAt:'2026-11-26T14:15:00+09:00',cursor:'abc+/=',category:undefined}));expect(p.get('roundAt')).toBe('2026-11-26T14:15:00+09:00');expect(p.get('cursor')).toBe('abc+/=');expect(p.has('category')).toBe(false);});
  it('미수집 null과 실제 0 분리',()=>{expect(numberOrNull(null)).toBeNull();expect(numberOrNull(0)).toBe(0);expect(()=>numberOrNull('0')).toThrow();});
  it('제한된 점수와 상태의 재표시 방지',()=>{const t=item({topicId:'01a1cd33-8133-7798-8207-149471e273a8',name:'fixture',category:'26',firstSeenAt:'2026-11-26',state:'RISING',sampleCount:100,forecastScore:90,daily:[1,2]},true);expect(t.state).toBeNull();expect(t.sampleCount).toBeNull();expect(t.forecastScore).toBeNull();expect(t.daily).toEqual([]);});
});
