import {useCallback, useEffect, useState} from 'react';
import {Select} from '../../../shared/ui/FormControl';
import {Button} from '../../../shared/ui/Button';
import {ApiClient} from '../../../shared/api/client';
import {useCursorResource} from '../../../shared/hooks/useCursorResource';
import {CursorMore} from '../../../shared/ui/CursorMore';
import {ResourcePanel} from '../../../shared/ui/ResourcePanel';
import {evidencePage, type EvidencePlatform, type EvidenceLink} from '../evidence';
import {PlaybackDialog, SaveReferenceDialog} from '../../references/ReferenceDialogs';
import {youtubeId, type MediaRef} from '../../references/api';
import {dateKst} from './TrendVisuals';

type AdFilter = ''|'A'|'N'|'U';
interface EvidenceSelection {key:string;period:'7d'|'30d';platform:EvidencePlatform;label:AdFilter}

const labels = {A:'광고 표시', N:'광고 표시 없음', U:'광고 표시 확인 불가'};

interface EvidenceCardProps {
    video: EvidenceLink;
    platform: EvidencePlatform;
    restricted: boolean;
    compact: boolean;
    readOnly: boolean;
    onPlay: (media: MediaRef) => void;
    onSave: (media: MediaRef) => void;
}

function EvidenceCard({video: v, platform, restricted, compact, readOnly, onPlay, onSave}: EvidenceCardProps) {
    const media = {...v, platform, expired:false};
    const canUseYoutubeActions = !restricted && platform === 'YOUTUBE' && !!youtubeId(media);
    const playbackStatus = v.availability === 'UNAVAILABLE' ? '재생 불가'
        : v.availability === 'NOT_EMBEDDABLE' ? '삽입 재생 불가'
        : v.availability === 'AVAILABLE' ? '재생 가능' : '재생 상태 미확인';
    const source = readOnly ? <span className="small muted">시연용 영상</span>
        : v.availability === 'UNAVAILABLE' && !restricted ? <span>영상 이용 불가</span>
        : <a href={v.url} target="_blank" rel="noopener noreferrer">근거 영상 보기 ↗</a>;
    const controls = canUseYoutubeActions && <>
        <Button size="small" onClick={() => onPlay(media)}>{v.availability === 'AVAILABLE' ? '재생' : '재생 상태 확인'}</Button>
        <Button size="small" onClick={() => onSave(media)}>+ 참고 저장</Button>
    </>;
    const cover = !restricted && (v.title || !compact) && <div className={compact ? 'ref-poster video-img' : 'video-img cover30'}>
        <div className="thumb-fallback30">{compact ? (platform === 'YOUTUBE' ? 'YouTube' : 'Instagram') : platform === 'YOUTUBE' ? '영상 미리보기' : 'Instagram 원본 보기'}</div>
        {!readOnly && v.title && platform === 'YOUTUBE' && youtubeId(media) && <img src={`https://i.ytimg.com/vi/${v.externalId}/mqdefault.jpg`} alt={`${v.title} 썸네일`} loading="lazy" decoding="async" referrerPolicy="no-referrer" onError={e => {e.currentTarget.style.display = 'none';}}/>}
        {!compact && <span className="cover-label30">{platform}</span>}
    </div>;

    // 정책 제한 시 원본 링크만 노출한다.
    if (restricted) return <article className={compact ? 'ref-video' : 'video-tile video-tile30 evidence-link-only'}>
        {cover}
        <div className={compact ? 'ref-video-content' : 'video-content'}>
            {!restricted && v.title && <>
                <b>{v.title}</b>
                <p>{v.channelTitle ?? ''}{v.publishedAt ? ' · '+dateKst(v.publishedAt) : ''}</p>
                {v.adLabel && <p>{labels[v.adLabel]}</p>}
                {v.availability === 'UNAVAILABLE' && <p>재생 불가</p>}
                {v.availability === 'NOT_EMBEDDABLE' && <p>삽입 재생 불가</p>}
            </>}
            <div className="video-actions">{source}{controls}</div>
        </div>
    </article>;

    // 데이터 유무에 관계없이 같은 정보는 같은 행에 배치한다.
    const published = v.publishedAt ? dateKst(v.publishedAt) : '게시일 정보 없음';
    const channel = v.channelTitle || '채널 정보 없음';
    return <article className={compact ? "ref-video evidence-compact-card" : "video-tile video-tile30 evidence-card"}>
        {cover}
        <div className={compact ? "ref-video-content evidence-card-content" : "video-content evidence-card-content"}>
            <b className="evidence-title" title={v.title ?? undefined}>{v.title || '제목 정보 없음'}</b>
            <div className="evidence-meta"><span title={channel}>{channel}</span><span title={published}>{published}</span></div>
            <p className="evidence-ad">{v.adLabel ? labels[v.adLabel] : '광고 표시 정보 없음'}</p>
            <p className="evidence-playback">{platform === 'YOUTUBE' ? playbackStatus : ''}</p>
            <div className="video-actions evidence-actions">
                <div className="evidence-source">{source}</div>
                <div className="evidence-buttons">{controls}</div>
            </div>
        </div>
    </article>;
}

function EvidenceLoading() {
    return <div className="related-grid30 evidence-loading" aria-hidden="true">
        {Array.from({length:4}, (_, i) => <div className="evidence-loading-card" key={i}>
            <div className="evidence-loading-cover"/>
            <div className="evidence-loading-content"><div/><div/><div/><div/><div/></div>
        </div>)}
    </div>;
}

interface EvidenceSectionProps {
    fixedPlatform?: EvidencePlatform; compact?: boolean; client: ApiClient; topicId: string;
    restricted: boolean; revision: number; instagramEnabled: boolean; initialPeriod?: '7d'|'30d';
    initialPlatform?: EvidencePlatform; day?: string|null; projectId?: string; onReferenceSaved?: () => void;
    topicName?: string; category?: string; readOnly?: boolean; onAuth?: () => void;
}

export function EvidenceSection({client, topicId, restricted, revision, instagramEnabled, initialPeriod='7d', initialPlatform='YOUTUBE', day=null, projectId, onReferenceSaved, topicName='', category='', readOnly=false, onAuth, fixedPlatform, compact=false}: EvidenceSectionProps) {
    const [play, setPlay] = useState<MediaRef|null>(null), [save, setSave] = useState<MediaRef|null>(null), [notice, setNotice] = useState('');
    const session = client.getSession();
    const selectionKey=JSON.stringify([topicId,initialPeriod,initialPlatform,day]);
    const initialSelection: EvidenceSelection={key:selectionKey,period:initialPeriod,platform:initialPlatform,label:''};
    const [selection,setSelection]=useState<EvidenceSelection>(initialSelection);
    // Chart-driven filter changes reset the query synchronously, without replacing the panel DOM.
    const current=selection.key===selectionKey?selection:initialSelection;
    if(current!==selection)setSelection(current);
    const {period,platform:chosen,label}=current;
    const setPeriod=(period:'7d'|'30d')=>setSelection(old=>({...old,period}));
    const setPlatform=(platform:EvidencePlatform)=>setSelection(old=>({...old,platform}));
    const setLabel=(label:AdFilter)=>setSelection(old=>({...old,label}));
    const platform = fixedPlatform ?? (instagramEnabled ? chosen : 'YOUTUBE');
    const selectedDay = day && period === initialPeriod && platform === initialPlatform ? day : null;
    useEffect(() => {setPlay(null); setSave(null); setNotice('');}, [topicId, platform, period, label, day, restricted, revision, session.revision]);
    const load = useCallback((signal: AbortSignal, cursor?: string) => evidencePage(client, topicId, platform, period, restricted, signal, selectedDay, cursor, label || undefined), [client, topicId, platform, period, restricted, selectedDay, label]);
    const r = useCursorResource(JSON.stringify([topicId, platform, period, restricted, revision, day, label]), load, v => v.externalId, true, (a,b) => a.restricted === b.restricted);
    const requestSave = (media: MediaRef) => {if (!session.authenticated) {onAuth?.(); return;} setSave(media);};
    return <section className={`detail-section related30 evidence23 ${compact ? 'evidence-compact' : 'evidence-standard'}`} id={platform === 'INSTAGRAM' ? 'instagramEvidence' : 'evidence23'}>
        <div className="heading23">
            <h2 className={compact ? 'sr' : undefined}>{platform === 'INSTAGRAM' ? 'Instagram 게시물' : '관련 영상'}</h2>
            <div className="toolbar">
                <div className="seg">{(['7d','30d'] as const).map(p => <button key={p} className={p === period ? 'active' : ''} aria-pressed={p === period} onClick={() => setPeriod(p)}>{p === '7d' ? '7일' : '30일'}</button>)}</div>
                {!fixedPlatform && <Select appearance="compact" value={platform} aria-label="근거 플랫폼" onChange={e => setPlatform(e.target.value === 'INSTAGRAM' ? 'INSTAGRAM' : 'YOUTUBE')}><option value="YOUTUBE">YouTube</option>{instagramEnabled && <option value="INSTAGRAM">Instagram</option>}</Select>}
                {!restricted && <Select appearance="compact" className="evidence-ad-filter" aria-label="광고 표시 필터" value={label} onChange={e => {const v=e.target.value; setLabel(v === 'A' || v === 'N' || v === 'U' ? v : '');}}><option value="">전체 광고 표시</option>{Object.entries(labels).map(([k,v]) => <option key={k} value={k}>{v}</option>)}</Select>}
            </div>
        </div>
        <p className="related-note30">{restricted ? '현재 제공 범위: 근거 영상 원본 링크.' : compact ? `${topicName} 관련 영상` : '트렌드 분석의 근거 영상과 광고 표시를 확인하세요.'}  {compact && selectedDay ? `선택 날짜: ${selectedDay}` : ''}</p>
        {!compact && day && <p className="evidence-day" style={{visibility: selectedDay ? 'visible' : 'hidden'}}>선택 날짜: {day}</p>}
        <div className={compact ? 'evidence-compact-results' : 'evidence-results'}>
            <ResourcePanel resource={r} stable="content" placeholder={compact ? <div className="compact-evidence-placeholder"><EvidenceLoading/></div> : <EvidenceLoading/>}>{data => data.items.length ? <div className={compact ? 'studio-reference-list' : 'video-grid related-grid30'}>{data.items.map(v => <EvidenceCard key={`${platform}:${v.externalId}`} video={v} platform={platform} restricted={restricted || data.meta.restricted} compact={compact} readOnly={readOnly} onPlay={setPlay} onSave={requestSave}/>)}</div> : <p className={compact ? 'empty' : 'empty evidence-empty'}>해당 기간에 공개된 근거 영상이 없습니다.</p>}</ResourcePanel>
        </div>
        <CursorMore hasMore={!!r.data?.nextCursor} busy={r.busy} error={r.pageError} onMore={r.more}/>
        {notice && <p role="status" className="small muted">{notice}</p>}
        {play && r.data && !restricted && !r.data.meta.restricted && <PlaybackDialog client={client} scope={session.revision} media={play} readOnly={readOnly} onClose={() => setPlay(null)}/>}
        {save && r.data && !restricted && !r.data.meta.restricted && session.authenticated && <SaveReferenceDialog key={session.revision} client={client} scope={session.revision} media={save} readOnly={readOnly} projectId={projectId} topic={{id:topicId, name:topicName || '선택한 주제', category}} onClose={() => setSave(null)} onSaved={() => {setSave(null); setNotice('참고 영상을 저장했습니다.'); onReferenceSaved?.();}}/>}
    </section>;
}
