import {ApiClient,ApiError,list,object,text} from '../../shared/api/client';
import {type GenerationCommand,type GenerationStatus,type StudioInput,getRequest} from './api';
import {record,validateDraft,tones} from './draft';
export type Feature='CONTENT_IDEA'|'SCRIPT';
export interface GenerationResult {requestId:string;projectId:string;feature:Feature;status:GenerationStatus;completedCount:number;reservedCredits:number;chargedCredits:number|null;result:Record<string,unknown>;}
const statuses=['RESERVED','STREAMING','SUCCEEDED','FAILED','CANCELLED','EXPIRED'];
export const running=(status:GenerationStatus)=>status==='RESERVED'||status==='STREAMING';
export function parseGeneration(raw:unknown,projectId:string,id?:string):GenerationResult{
 const v=object(raw);if(v.projectId!==projectId||id&&v.requestId!==id||!statuses.includes(String(v.status))||!['CONTENT_IDEA','SCRIPT'].includes(String(v.feature)))throw new Error('생성 응답 계약 오류');
 const count=(k:string)=>{const n=v[k];if(typeof n!=='number'||!Number.isSafeInteger(n)||n<0)throw new Error('생성 수치 계약 오류');return n;};
 const completedCount=count('completedCount');if(completedCount>(v.feature==='SCRIPT'?1:3))throw new Error('생성 개수 계약 오류');
 return {requestId:text(v.requestId),projectId,feature:v.feature as Feature,status:v.status as GenerationStatus,completedCount,reservedCredits:count('reservedCredits'),chargedCredits:v.chargedCredits==null?null:count('chargedCredits'),result:record(v.result)};
}
export function generationInput(draft:Record<string,unknown>,format:string):StudioInput{
 validateDraft(draft);if(typeof draft.tone!=='string'||!(draft.tone in tones))throw new Error('기획 설정에서 분위기를 선택해 주세요.');
 if(format==='SHORTS'&&draft.lengthSec!==30&&draft.lengthSec!==60)throw new Error('영상 길이를 선택해 주세요.');
 const brief=Object.fromEntries(Object.entries(record(draft.brief)).filter((entry):entry is [string,string]=>typeof entry[1]==='string'));
 return {tone:draft.tone,...(format==='SHORTS'?{lengthSec:draft.lengthSec as 30|60}:{}),useChannelProfile:draft.useChannelProfile===true,brief};
}
export function wait(ms:number,signal:AbortSignal){return new Promise<void>((resolve,reject)=>{if(signal.aborted){reject(new DOMException('Aborted','AbortError'));return;}const abort=()=>{clearTimeout(timer);reject(new DOMException('Aborted','AbortError'));};const timer=setTimeout(()=>{signal.removeEventListener('abort',abort);resolve();},ms);signal.addEventListener('abort',abort,{once:true});});}
export async function recoverGeneration(client:ApiClient,projectId:string,id:string,signal:AbortSignal,onResult:(result:GenerationResult)=>void,interval=2000){
 while(!signal.aborted){const result=parseGeneration(await getRequest(client,id,signal),projectId,id);if(signal.aborted)break;onResult(result);if(!running(result.status))return result;await wait(interval,signal);}
 throw new DOMException('Aborted','AbortError');
}
export async function generationHistory(client:ApiClient,projectId:string,signal?:AbortSignal){return list(object(await client.json(`/ai/requests?projectId=${encodeURIComponent(projectId)}&limit=10`,{auth:true,workspace:true,signal})).items).map(v=>parseGeneration(v,projectId));}
// 거절된 요청과 전송 결과가 불명확한 요청을 구분한다. 불명확하면 같은 본문/키만 재사용한다.
export function uncertain(error:unknown){return !(error instanceof ApiError)||error.status>=500||error.status===401;}
export function regeneration(command:GenerationCommand,previous:string|null):GenerationCommand{return previous?{...command,body:{...command.body,regenerateFrom:previous}}:command;}
