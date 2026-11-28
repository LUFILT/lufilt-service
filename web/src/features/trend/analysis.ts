import {ApiClient,list,numberOrNull,object,query,text} from '../../shared/api/client';
import {item,type TrendItem} from './api';
export type AnalysisPeriod='7d'|'30d';
export type Platform='YOUTUBE'|'INSTAGRAM'|'NAVER';
export interface Counts {n:number;a:number;u:number}
export interface PeriodSummary {count:number|null;prevCount:number|null;growthPct:number|null}
export interface Series {days:string[];youtube:(Counts|null)[];instagram:(Counts|null)[];naver:(number|null)[];summary:Partial<Record<'YOUTUBE'|'INSTAGRAM',PeriodSummary>>}
export interface TopicDetail extends TrendItem {roundAt:string;restricted:boolean;score:number|null;scoreDelta:number|null;unknownRatio:number|null;forecastFlag:string|null;firstRisingAt:string|null;platforms:{platform:string;state:string|null;count:number|null;prevCount:number|null;growthPct:number|null;adRatio:number|null;unknownRatio:number|null;channels:number|null;comparable:boolean}[];forecast:{asOfDate:string;score:number|null;scoreDelta:number|null;flag:string;platforms:string[]}|null}
const nullableText=(v:unknown)=>v==null?null:text(v);
function count(v:unknown){if(typeof v!=='number'||!Number.isSafeInteger(v)||v<0)throw new Error('집계 수 형식 오류');return v;}
function counts(v:unknown):Counts|null{if(v===null)return null;const r=object(v);return {n:count(r.n),a:count(r.a),u:count(r.u)};}
export function parseSeries(value:unknown,period:AnalysisPeriod,instagramEnabled:boolean):Series{
 const r=object(value);if(r.restricted===true)throw new Error('데이터 이용 승인 전입니다.');const days=list(r.days).map(text);if(days.length!==Number.parseInt(period)||days.some((d,i)=>!/^\d{4}-\d{2}-\d{2}$/.test(d)||!Number.isFinite(Date.parse(d))||(i>0&&d<=days[i-1])))throw new Error('추이 날짜 계약 오류');
 const s=object(r.series),rawSummary=object(r.summary),summary:Series['summary']={};
 function entries<T>(raw:unknown,parse:(v:unknown)=>T):T[]{if(raw==null)return [];const arr=list(raw);if(arr.length!==days.length)throw new Error('추이 날짜와 자료 수가 다릅니다.');return arr.map(parse);}
 for(const p of ['YOUTUBE','INSTAGRAM'] as const){if(p==='INSTAGRAM'&&!instagramEnabled)continue;if(rawSummary[p]!=null){const x=object(rawSummary[p]);summary[p]={count:numberOrNull(x.count),prevCount:period==='30d'?null:numberOrNull(x.prevCount),growthPct:period==='30d'?null:numberOrNull(x.growthPct)};}}
 return {days,youtube:entries(s.YOUTUBE,counts),instagram:instagramEnabled?entries(s.INSTAGRAM,counts):[],naver:entries(s.NAVER,v=>{const n=numberOrNull(v);if(n!==null&&(n<0||n>100))throw new Error('검색 관심도 범위 오류');return n;}),summary};
}
export async function series(client:ApiClient,id:string,period:AnalysisPeriod,instagramEnabled:boolean,signal:AbortSignal){return parseSeries(await client.json(`/topics/${encodeURIComponent(id)}/timeseries`+query({period}),{signal}),period,instagramEnabled);}
export function parseDetail(value:unknown,id:string,roundAt:string,restricted:boolean,instagramEnabled:boolean):TopicDetail{
 const v=object(value);if(v.roundAt!==roundAt||v.topicId!==id)throw new Error('상세 회차 또는 주제 불일치');const limited=restricted||v.restricted===true;const base=item(v,limited);const f=limited||v.forecast==null?null:object(v.forecast);
 return {...base,roundAt,restricted:limited,score:limited?null:numberOrNull(v.score),scoreDelta:limited?null:numberOrNull(v.scoreDelta),unknownRatio:limited?null:numberOrNull(v.unknownRatio),forecastFlag:limited?null:nullableText(v.forecastFlag),firstRisingAt:limited?null:nullableText(v.firstRisingAt),platforms:limited||v.platforms==null?[]:list(v.platforms).map(raw=>{const p=object(raw);return {platform:text(p.platform),state:nullableText(p.state),count:numberOrNull(p.count),prevCount:numberOrNull(p.prevCount),growthPct:p.comparable===true?numberOrNull(p.growthPct):null,adRatio:numberOrNull(p.adRatio),unknownRatio:numberOrNull(p.unknownRatio),channels:numberOrNull(p.channels),comparable:p.comparable===true};}).filter(p=>p.platform!=='INSTAGRAM'||instagramEnabled),forecast:f?{asOfDate:text(f.asOfDate),score:numberOrNull(f.score),scoreDelta:numberOrNull(f.scoreDelta),flag:text(f.flag),platforms:list(f.platforms).map(text).filter(p=>p!=='INSTAGRAM'||instagramEnabled)}:null};
}
export async function topicDetail(client:ApiClient,id:string,roundAt:string,restricted:boolean,instagramEnabled:boolean,signal:AbortSignal){return parseDetail(await client.json(`/topics/${encodeURIComponent(id)}`+query({roundAt}),{signal}),id,roundAt,restricted,instagramEnabled);}
export async function related(client:ApiClient,id:string,signal:AbortSignal){const r=object(await client.json(`/topics/${encodeURIComponent(id)}/related?limit=4`,{signal}));return list(r.items).map(raw=>{const t=object(raw);return {id:text(t.topicId),name:text(t.name)};});}
export async function searchTopics(client:ApiClient,q:string,category:string,signal:AbortSignal){const r=object(await client.json('/topics/search'+query({q,category,limit:10}),{signal}));return list(r.items).map(raw=>{const t=object(raw);return {id:text(t.topicId),name:text(t.name),category:text(t.category)};});}
