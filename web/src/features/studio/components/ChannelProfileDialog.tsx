import { Select, Input, Textarea } from '../../../shared/ui/FormControl';
import { Button } from '../../../shared/ui/Button';
import {useState} from 'react';
import {ApiClient,object} from '../../../shared/api/client';
import {useApiObject} from '../../../shared/hooks/useApiResource';
import {useMutation} from '../../../shared/hooks/useMutation';
import {Modal} from '../../../shared/ui/Modal';
import {ResourcePanel} from '../../../shared/ui/ResourcePanel';
import {categories} from '../../trend/api';
import {stringValue} from '../draft';
function Form({data,client,scope,readOnly,onClose}:{data:Record<string,unknown>;client:ApiClient;scope:number;readOnly:boolean;onClose:()=>void}){
 const [category,setCategory]=useState(stringValue(data.category)),[audience,setAudience]=useState(stringValue(data.audience)),[tone,setTone]=useState(stringValue(data.tone)),[titles,setTitles]=useState(Array.isArray(data.sampleTitles)?data.sampleTitles.filter(v=>typeof v==='string').join('\n'):'');const m=useMutation(client,scope);const sampleTitles=titles.split('\n').map(s=>s.trim()).filter(Boolean);const valid=sampleTitles.length<=10&&sampleTitles.every(s=>Array.from(s).length<=100)&&Array.from(audience).length<=100&&Array.from(tone).length<=30;
 return <form className="stack" onSubmit={e=>{e.preventDefault();if(readOnly||!valid)return;void m.run(()=>client.json('/channel-profile',{method:'PUT',auth:true,workspace:true,body:{category:category||null,audience,tone,sampleTitles}}).then(object),onClose);}}><fieldset className="editor-fieldset" disabled={m.busy}><label className="studio-read-field"><span className="field-label">분야</span><Select value={category} onChange={e=>setCategory(e.target.value)}><option value="">선택 안 함</option>{Object.entries(categories).map(([id,label])=><option key={id} value={id}>{label}</option>)}</Select></label><label><span className="field-label">주 시청층</span><Input maxLength={100} value={audience} onChange={e=>setAudience(e.target.value)}/></label><label><span className="field-label">말투</span><Input maxLength={30} value={tone} onChange={e=>setTone(e.target.value)}/></label><label><span className="field-label">최근 영상 제목 (한 줄에 하나, 최대 10개)</span><Textarea rows={5} value={titles} onChange={e=>setTitles(e.target.value)}/></label></fieldset>{!valid&&<p role="alert">영상 제목은 최대 10개, 각 100자까지 입력할 수 있습니다.</p>}{m.error&&<p role="alert">{m.error}</p>}<div className="modal-actions"><Button type="button" disabled={m.busy} onClick={onClose}>취소</Button><Button variant="primary" disabled={readOnly||!valid||m.blocked}>저장</Button></div></form>;
}
export function ChannelProfileDialog(props:{client:ApiClient;scope:number;readOnly:boolean;onClose:()=>void}){const data=useApiObject(props.client,'/channel-profile',props.scope);return <Modal title="채널 정보 입력" onClose={props.onClose}><p className="small muted">채널 연동 없이 직접 입력합니다.</p><ResourcePanel resource={data}>{value=><Form {...props} data={value}/>}</ResourcePanel></Modal>;}
