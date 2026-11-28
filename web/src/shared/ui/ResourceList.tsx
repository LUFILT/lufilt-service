import {ApiClient} from '../api/client';
import {useApiItems} from '../hooks/useApiResource';
import {ResourcePanel} from './ResourcePanel';
function nested(value:unknown):Record<string,unknown>{return value&&typeof value==='object'&&!Array.isArray(value)?Object.fromEntries(Object.entries(value)):{};}
export function ResourceList({client,scope,path,title,kind='workspace',auth=true,workspace=true,field='items'}:{client:ApiClient;scope:number;path:string;title:string;kind?:'dashboard'|'workspace';auth?:boolean;workspace?:boolean;field?:string}){
 const resource=useApiItems(client,path,scope,auth,workspace,field);
 const identify=(r:Record<string,unknown>)=>{const topic=nested(r.topic);return String(r.projectId??r.topicId??r.notificationId??r.referenceId??r.versionId??r.productId??r.orderId??r.groupId??topic.topicId??'')+'|'+String(r.roundAt??'');};
 return <section className={kind==='dashboard'?'dash-panel':'ws-card'}><div className={kind==='dashboard'?'dash-panel-head':'ws-card-head'}><h2>{title}</h2></div><ResourcePanel resource={resource}>{items=>items.length?<>{items.map(r=>{const topic=nested(r.topic);const name=r.title??r.topicName??r.name??r.productName??r.memo??topic.name??r.kind??'항목';return <div className="project-inline" key={identify(r)}><div><b>{String(name)}</b><small>{String(r.status??r.state??topic.state??r.toState??r.alertMode??r.kind??r.createdAt??'')}</small></div></div>;})}</>:<div className="empty">표시할 항목이 없습니다.</div>}</ResourcePanel></section>;
}
