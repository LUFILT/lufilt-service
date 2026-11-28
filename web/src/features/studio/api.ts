import {ApiClient,object,query,text,uuid} from '../../shared/api/client';
import {readSse,type SseEvent} from '../../shared/api/sse';
export interface StudioInput {tone:string;lengthSec?:30|60;useChannelProfile:boolean;brief:Record<string,string>}
export interface ProjectRef {projectId:string;title:string;format:string;topicId:string|null;version:number;draft:Record<string,unknown>;etag:string|null}
export type GenerationStatus='RESERVED'|'STREAMING'|'SUCCEEDED'|'FAILED'|'CANCELLED'|'EXPIRED';
export interface GenerationCommand {path:'/ai/content-ideas'|'/ai/scripts';key:string;body:Record<string,unknown>}
export function ideaCommand(projectId:string,input:StudioInput):GenerationCommand{return {path:'/ai/content-ideas',key:uuid(),body:{projectId,input}};}
export function scriptCommand(ideaRequestId:string,candidateNo:number,input:StudioInput):GenerationCommand{return {path:'/ai/scripts',key:uuid(),body:{ideaRequestId,candidateNo,input}};}
export async function generate(client:ApiClient,command:GenerationCommand,onEvent:(event:SseEvent)=>void,signal:AbortSignal){const r=await client.send(command.path,{method:'POST',body:command.body,idempotencyKey:command.key,auth:true,workspace:true,stream:true,refreshOnExpired:true,signal});if(r.status===202||r.headers.get('Content-Type')?.includes('application/json'))return text(object(await r.json()).requestId);let id:string|undefined;await readSse(r,e=>{if(e.event==='reserved'||e.event==='done'){const data=object(JSON.parse(e.data));if(typeof data.requestId==='string')id=data.requestId;}onEvent(e);},signal);return id;}
export function getRequest(client:ApiClient,id:string,signal?:AbortSignal){return client.json(`/ai/requests/${encodeURIComponent(id)}`,{auth:true,workspace:true,signal});}
export function cancelRequest(client:ApiClient,id:string){return client.json(`/ai/requests/${encodeURIComponent(id)}/cancel`,{method:'POST',auth:true,workspace:true,refreshOnExpired:true});}
export function createProject(client:ApiClient,body:{title:string;topicId:string;format:string},key:string){return client.json('/projects',{method:'POST',auth:true,workspace:true,idempotencyKey:key,body});}
export async function project(client:ApiClient,id:string,signal?:AbortSignal):Promise<ProjectRef>{const revision=client.getSession().revision;const result=await parseProjectResponse(await client.send(`/projects/${encodeURIComponent(id)}`,{auth:true,workspace:true,signal}),id);if(client.getSession().revision!==revision||signal?.aborted)throw new Error('종료된 요청');return result;}
export async function saveDraft(client:ApiClient,id:string,draft:Record<string,unknown>,etag:string){if(new TextEncoder().encode(JSON.stringify(draft)).length>65536)throw new Error('초안은 64KB 이하여야 합니다.');if(!etag)throw new Error('ETag가 필요합니다.');return client.send(`/projects/${encodeURIComponent(id)}`,{method:'PATCH',auth:true,workspace:true,etag,body:{draft}});}
export function applyResult(client:ApiClient,id:string,requestId:string,candidateNo:number|undefined,etag:string){return client.send(`/projects/${encodeURIComponent(id)}/apply`,{method:'POST',auth:true,workspace:true,etag,body:{requestId,candidateNo}});}
export function requests(client:ApiClient,id:string,signal?:AbortSignal){return client.json('/ai/requests'+query({projectId:id,limit:10}),{auth:true,workspace:true,signal});}

// 최신 계약 23~25쪽: 응답의 버전과 ETag를 그대로 이어 사용한다.
export async function parseProjectResponse(response:Response,id:string):Promise<ProjectRef>{
 const v=object(await response.json());const etag=response.headers.get('ETag');
 if(v.projectId!==id||typeof v.version!=='number'||!Number.isSafeInteger(v.version)||v.version<1||etag!==`"${v.version}"`)throw new Error('프로젝트 응답 버전 계약 오류');
 return {projectId:id,title:text(v.title),format:text(v.format),topicId:v.topic==null?null:text(object(v.topic).topicId),version:v.version,draft:object(v.draft),etag};
}
export async function patchProject(client:ApiClient,id:string,etag:string,body:Record<string,unknown>){
 if(!etag)throw new Error('ETag가 필요합니다.');
 const revision=client.getSession().revision;
 const response=await client.send(`/projects/${encodeURIComponent(id)}`,{method:'PATCH',auth:true,workspace:true,etag,body});
 const result=await parseProjectResponse(response,id);if(client.getSession().revision!==revision)throw new Error('종료된 세션');return result;
}
export async function saveVersion(client:ApiClient,id:string,memo:string,etag:string|null,draft?:Record<string,unknown>){
 if(Array.from(memo).length>60||(!draft&&!etag))throw new Error('버전 저장 조건 오류');
 const response=await client.send(`/projects/${encodeURIComponent(id)}/versions`,{method:'POST',auth:true,workspace:true,etag:draft?undefined:etag??undefined,body:draft?{memo,draft}:{memo}});
 if(response.status!==201)throw new Error('버전 저장 응답 오류');return object(await response.json());
}
export async function restoreVersion(client:ApiClient,id:string,versionId:string,etag:string){
 if(!etag)throw new Error('ETag가 필요합니다.');
 return parseProjectResponse(await client.send(`/projects/${encodeURIComponent(id)}/versions/${encodeURIComponent(versionId)}/restore`,{method:'POST',auth:true,workspace:true,etag}),id);
}
export async function removeProject(client:ApiClient,id:string){const response=await client.send(`/projects/${encodeURIComponent(id)}`,{method:'DELETE',auth:true,workspace:true});if(response.status!==204)throw new Error('삭제 응답 오류');}
