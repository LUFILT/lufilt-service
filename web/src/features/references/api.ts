import {ApiClient,object,text} from '../../shared/api/client';
export type MediaPlatform='YOUTUBE'|'INSTAGRAM';
export interface MediaRef {platform:MediaPlatform;externalId:string|null;url:string;title:string|null;availability:string|null;expired:boolean;referenceId?:string}
// 서버가 준 링크만 허용하며 iframe 주소는 검증된 YouTube ID에서 만든다.
export function mediaUrl(raw:unknown,platform?:MediaPlatform){
 const u=new URL(text(raw));const hosts=platform==='YOUTUBE'?['youtube.com','www.youtube.com','m.youtube.com','youtu.be']:platform==='INSTAGRAM'?['instagram.com','www.instagram.com']:['youtube.com','www.youtube.com','m.youtube.com','youtu.be','instagram.com','www.instagram.com'];
 if(u.protocol!=='https:'||u.username||u.password||u.port||!hosts.includes(u.hostname))throw new Error('허용되지 않은 영상 링크');return u.href;
}
export function storedMedia(raw:unknown):MediaRef {const v=object(raw);const expired=v.expired===true;const url=mediaUrl(v.url);const platform=v.platform==='YOUTUBE'||v.platform==='INSTAGRAM'?v.platform:new URL(url).hostname.includes('instagram.com')?'INSTAGRAM':'YOUTUBE';return {referenceId:text(v.referenceId),platform,url:mediaUrl(url,platform),externalId:expired?null:text(v.externalId),title:expired?null:typeof v.title==='string'?v.title:null,availability:null,expired};}
// 저장 및 재생 대상이 원본 URL과 동일한 영상인지 확인한다.
export function youtubeId(v:MediaRef):string|null {
 if(v.platform!=='YOUTUBE'||!v.externalId||!/^[A-Za-z0-9_-]{11}$/.test(v.externalId))return null;
 try{const u=new URL(mediaUrl(v.url,'YOUTUBE'));const segments=u.pathname.split('/').filter(Boolean);const id=u.hostname==='youtu.be'?segments[0]:u.pathname==='/watch'?u.searchParams.get('v'):['shorts','live','embed'].includes(segments[0])?segments[1]:null;return id===v.externalId?v.externalId:null;}catch{return null;}
}
export function embedUrl(v:MediaRef){return !v.expired&&v.platform==='YOUTUBE'&&(v.availability==='AVAILABLE'||(v.availability===null&&!!v.referenceId))&&youtubeId(v)?`https://www.youtube-nocookie.com/embed/${youtubeId(v)}?rel=0`:null;}
export async function addReference(client:ApiClient,projectId:string,media:MediaRef){if(!projectId.trim()||media.expired||!youtubeId(media))throw new Error('저장할 수 없는 참고 영상입니다.');const r=await client.send(`/projects/${encodeURIComponent(projectId)}/references`,{auth:true,workspace:true,method:'POST',body:{platform:'YOUTUBE',externalId:media.externalId}});if(![200,201].includes(r.status))throw new Error('참고 영상 저장 응답 오류');const saved=storedMedia(await r.json());if(saved.platform!==media.platform||(!saved.expired&&saved.externalId!==media.externalId))throw new Error('저장된 참고 영상이 요청과 일치하지 않습니다.');return saved;}
export async function removeReference(client:ApiClient,projectId:string,referenceId:string){if(!projectId.trim()||!referenceId.trim())throw new Error('참고 영상 식별자가 없습니다.');const r=await client.send(`/projects/${encodeURIComponent(projectId)}/references/${encodeURIComponent(referenceId)}`,{auth:true,workspace:true,method:'DELETE'});if(r.status!==204)throw new Error('참고 영상 삭제 응답 오류');}
export async function reportPlayback(client:ApiClient,media:MediaRef,reason:'UNAVAILABLE'|'NOT_EMBEDDABLE'|'OTHER'){if(media.expired||!youtubeId(media))throw new Error('재생 신고 대상이 아닙니다.');const r=await client.send('/playback-reports',{method:'POST',body:{platform:media.platform,externalId:media.externalId,reason}});if(r.status!==202)throw new Error('재생 신고 응답 오류');}
