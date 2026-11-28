import {object} from '../../shared/api/client';
export const formats={SHORTS:'숏폼 영상',LONG_FORM:'롱폼 영상',CAMPAIGN:'브랜드 캠페인',RESEARCH:'상품 조사'};
export const tones={INFO:'정보 전달',REVIEW:'후기',COMPARISON:'제품 비교',BRAND_STORY:'브랜드 스토리'};
export const briefFields=[['channel','채널'],['audience','타깃'],['goal','목표'],['kpi','핵심 지표'],['message','핵심 메시지'],['hypothesis','콘텐츠 가설'],['cta','행동 유도'],['success','성과 판단 기준'],['schedule','제작·게시 일정'],['constraints','촬영·표기 조건']] as const;
export const strategyFields=[['title','제목'],['position','차별점'],['audience','타깃'],['message','핵심 메시지'],['hypothesis','콘텐츠 가설'],['outline','구성'],['script','대본'],['cta','행동 유도'],['kpi','핵심 지표']] as const;
export const record=(v:unknown)=>v==null?{}:object(v);
export const stringValue=(v:unknown)=>typeof v==='string'?v:'';
export const briefLimit=(key:string)=>key==='channel'||key==='audience'?100:500;
export const strategyLimit=(key:string)=>key==='title'?100:key==='script'?5000:1000;
export function validateDraft(draft:Record<string,unknown>){
 if(new TextEncoder().encode(JSON.stringify(draft)).length>65536)throw new Error('초안은 64KB 이하여야 합니다.');
 if(draft.tone!=null&&!Object.keys(tones).includes(String(draft.tone)))throw new Error('톤을 확인해 주세요.');
 if(draft.lengthSec!=null&&draft.lengthSec!==30&&draft.lengthSec!==60)throw new Error('영상 길이를 확인해 주세요.');
 for(const [group,fields,limit] of [['brief',briefFields,briefLimit],['strategy',strategyFields,strategyLimit]] as const){const value=record(draft[group]);for(const [key,label] of fields){const v=value[key];if(v!=null&&(typeof v!=='string'||Array.from(v).length>limit(key)))throw new Error(`${label}은 ${limit(key)}자 이하여야 합니다.`);}}
 return draft;
}
