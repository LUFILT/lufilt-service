import {useCallback,useState} from 'react';
import type {ApiClient} from '../../../shared/api/client';
import {useResource} from '../../../shared/hooks/useResource';
import {ResourcePanel} from '../../../shared/ui/ResourcePanel';
import type {Suggestion} from '../../../shared/ui/SearchSuggestions';
import {SavedReferences} from '../../references/ReferenceDialogs';
import {EvidenceSection} from '../../trend/components/EvidenceSection';
import {topicDetail} from '../../trend/analysis';
import type {RoundMeta} from '../../trend/api';
import {format} from '../../trend/components/TrendVisuals';

const referenceTabs=[['videos','참고 영상'],['data','데이터'],['saved','저장 자료']] as const;
type ReferenceTab=typeof referenceTabs[number][0];
interface Props {client:ApiClient;scope:number;projectId:string;topic?:Suggestion;meta?:RoundMeta;revision:number;readOnly:boolean}
function ReferenceMetrics({client,scope,topic,meta,revision}:Props){
    const topicId=topic?.id,roundAt=meta?.roundAt,restricted=meta?.restricted??true;
    const instagramEnabled=meta?.platformStatus.INSTAGRAM==='OK'||meta?.platformStatus.INSTAGRAM==='DELAYED';
    const load=useCallback((signal:AbortSignal)=>{
        if(!topicId||!roundAt)throw new Error('회차를 확인해 주세요.');
        return topicDetail(client,topicId,roundAt,restricted,instagramEnabled,signal);
    },[client,topicId,roundAt,restricted,instagramEnabled]);
    const resource=useResource(JSON.stringify([scope,topicId,roundAt,restricted,revision]),load,!!topicId&&!!roundAt&&!restricted);
    if(restricted)return <p className="empty">분석 지표 · 데이터 이용 승인 대기</p>;
    return <ResourcePanel resource={resource}>{data=>data.restricted?<p className="empty">데이터 이용 승인 전입니다.</p>:<div className="studio-meta"><div><small>7일 상승 점수</small><b>{format(data.forecastScore,'점')}</b></div><div><small>광고 표시 없는 영상·게시물</small><b>{format(data.sampleCount,'건')}</b></div></div>}</ResourcePanel>;
}
export function StudioReferencePanel(props:Props){
    const {client,scope,projectId,topic,meta,revision,readOnly}=props;
    const [tab,setTab]=useState<ReferenceTab>('videos');
    const [savedRevision,setSavedRevision]=useState(0);
    const instagramEnabled=meta?.platformStatus.INSTAGRAM==='OK'||meta?.platformStatus.INSTAGRAM==='DELAYED';
    const content=()=>{
        if(tab==='saved')return <SavedReferences key={`${savedRevision}:${revision}`} client={client} scope={scope} projectId={projectId} readOnly={readOnly} restricted={!meta||meta.restricted}/>;
        if(!topic||!meta)return <p className="empty">공개 회차와 프로젝트 주제를 확인할 수 없습니다.</p>;
        if(tab==='data')return <ReferenceMetrics {...props}/>;
        return <EvidenceSection compact client={client} topicId={topic.id} topicName={topic.name} category={topic.category} projectId={projectId} onReferenceSaved={()=>setSavedRevision(v=>v+1)} revision={revision} restricted={meta.restricted} instagramEnabled={instagramEnabled} readOnly={readOnly}/>;
    };
    return <section className="studio-card studio-reference-panel">
        <div className="studio-card-header"><h2>기획 참고 자료</h2></div>
        <div className="ref-tabs">{referenceTabs.map(([key,label])=><button key={key} className={key===tab?'active':''} aria-pressed={key===tab} onClick={()=>setTab(key)}>{label}</button>)}</div>
        <div className="ref-content studio-reference-content">{content()}</div>
    </section>;
}
