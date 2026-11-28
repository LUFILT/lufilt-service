import {useCallback} from 'react';
import {ApiClient,object,list,text} from '../../../shared/api/client';
import {useResource} from '../../../shared/hooks/useResource';
import {ResourcePanel} from '../../../shared/ui/ResourcePanel';
import {related} from '../analysis';
export type RecentTopic={id:string;name:string};
export function DetailSidebar({client,id,revision,onBack,onOpen,restricted,recent=[],backLabel='트렌드 탐색'}:{client:ApiClient;id:string;revision:number;onBack:()=>void;onOpen:(id:string)=>void;restricted:boolean;backLabel?:string;recent?:RecentTopic[]}){
 const session=client.getSession();
 const load=useCallback((signal:AbortSignal)=>related(client,id,signal),[client,id]);const r=useResource(JSON.stringify([id,revision]),load,!restricted,{owner:client,namespace:'related',maxAgeMs:20000});
 const savedLoad=useCallback(async(signal:AbortSignal)=>{const result=object(await client.json('/watchlist?sort=saved&limit=5',{auth:true,signal}));return list(result.items).map(raw=>{const row=object(raw),t=object(row.topic);return {id:text(t.topicId),name:text(t.name),removed:row.removed===true};});},[client]);
 const saved=useResource(JSON.stringify([session.revision,revision]),savedLoad,session.authenticated);
 const body=<><h2 className="side-title">최근 본 트렌드</h2>{recent.length?recent.map(t=><button className={`side-link ${t.id===id?'active':''}`} key={t.id} aria-current={t.id===id?'page':undefined} onClick={()=>{if(t.id!==id)onOpen(t.id);}}>{t.name}<span>›</span></button>):<p className="small muted side-empty">최근 본 트렌드가 없습니다.</p>}<div className="side-divider"/><h2 className="side-title">관심 키워드</h2>{session.authenticated?<ResourcePanel resource={saved}>{rows=>rows.length?rows.map(t=><button className="side-link" key={t.id} disabled={t.removed} onClick={()=>onOpen(t.id)}>{t.name}<span>★</span></button>):<p className="small muted side-empty">저장된 키워드가 없습니다.</p>}</ResourcePanel>:<p className="small muted side-empty">로그인하면 관심 키워드가 여기에 보입니다.</p>}<h2 className="side-title">관련 트렌드</h2>{restricted?<p className="small muted side-empty">공개 승인 전입니다.</p>:<ResourcePanel resource={r}>{rows=>rows.length?rows.map(t=><button className="side-link" key={t.id} aria-current={t.id===id?'page':undefined} onClick={()=>{if(t.id!==id)onOpen(t.id);}}>{t.name}<span>›</span></button>):<p className="small muted side-empty">관련 트렌드가 없습니다.</p>}</ResourcePanel>}</>;
 return <aside className="trend-page-sidebar detail-sidebar"><button type="button" className="side-return" onClick={onBack}>← {backLabel}</button><div className="detail-history-desktop trend-side-content">{body}</div><details className="phase9-mobile-history trend-side-content"><summary>최근 본 트렌드 · 관심 키워드</summary><div className="detail-history-mobile">{body}</div></details></aside>;
}
