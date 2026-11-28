import {ApiClient,object,list} from '../../shared/api/client';
import {storedMedia} from '../references/api';
import {briefFields,strategyFields,record,stringValue,formats} from './draft';
import type {ProjectRef} from './api';
// Markdown uses the current editor snapshot; no server mutation or synthetic metrics.
const plain=(v:unknown)=>stringValue(v).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');
const inline=(v:unknown)=>plain(v).replace(/[\r\n]+/g,' ').replace(/[\\`*_\[\]]/g,'\\$&');
export function buildMarkdown(project:ProjectRef,refs:unknown[],restricted:boolean,preview:boolean){
 const draft=project.draft,brief=record(draft.brief),strategy=record(draft.strategy);
 const lines=[`# ${inline(project.title)}`,'',`- 기획 유형: ${formats[project.format as keyof typeof formats]??inline(project.format)}`,`- 기준 버전: ${project.version} (현재 편집 초안)`,...(preview?['- 개발용 시연 자료 · 실제 결과 아님']:[]),'','## 기획 설정','',...briefFields.map(([k,label])=>`- ${label}: ${inline(brief[k])||'미작성'}`),'',...strategyFields.flatMap(([k,label])=>[`## ${label}`, '',plain(strategy[k])||'미작성','']),'## 참고 자료',''];
 for(const raw of refs){try{const m=storedMedia(raw);if(preview){lines.push('- 시연용 참고 자료 (실제 링크 없음)');continue;}const label=restricted||m.expired?'원본 링크':inline(m.title)||'원본 링크';lines.push(`- ${label}: <${m.url.replace(/>/g,'%3E')}>`);}catch{lines.push('- 유효하지 않은 참고 자료 링크 제외');}}
 if(!refs.length)lines.push('- 저장한 참고 자료 없음');return lines.join('\n')+'\n';
}
export async function exportMarkdown(client:ApiClient,project:ProjectRef,restricted:boolean|(()=>boolean),preview:boolean){
 const revision=client.getSession().revision;
 const data=object(await client.json(`/projects/${encodeURIComponent(project.projectId)}/references`,{auth:true,workspace:true}));
 if(revision!==client.getSession().revision)throw new Error('종료된 세션');
 return buildMarkdown(project,list(data.items),(typeof restricted==='function'?restricted():restricted)||data.restricted===true,preview);
}
export function downloadMarkdown(title:string,content:string){const url=URL.createObjectURL(new Blob([content],{type:'text/markdown;charset=utf-8'}));const a=document.createElement('a');a.href=url;a.download=(title.replace(/[\\/:*?"<>|\u0000-\u001f]/g,'_').slice(0,90)||'LUFILT')+'.md';document.body.appendChild(a);a.click();a.remove();window.setTimeout(()=>URL.revokeObjectURL(url),1200);}
