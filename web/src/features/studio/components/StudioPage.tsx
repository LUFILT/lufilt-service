import { Select } from '../../../shared/ui/FormControl';
import {WorkspaceHeading} from '../../../shared/ui/WorkspaceShell';
import { Button } from '../../../shared/ui/Button';
import { useCallback, useState, type ReactNode } from 'react';
import { ApiClient } from '../../../shared/api/client';
import { useResource } from '../../../shared/hooks/useResource';
import { ResourcePanel } from '../../../shared/ui/ResourcePanel';
import { StudioReferencePanel } from './StudioReferencePanel';
import { CreateProjectDialog } from '../../projects/components/ProjectDialogs';
import { formats } from '../draft';
import type { RoundMeta } from '../../trend/api';
import { useParsedApi } from '../../../shared/hooks/useApiResource';
import {parseProjectSummaries} from '../../projects/projectSummary';
import { project } from '../api';
import { StudioEditor, type Tab, type SaveStatus } from './StudioEditor';
const tabs = [['setup', '기획 설정'], ['ideas', '전략 후보'], ['board', '대본·전략'], ['review', '검토·버전']] as const;
function SelectedProject({ client, scope, id, tab, onTab, readOnly, onDirty, renderFrame, restricted }: {
    restricted: boolean;
    renderFrame: (actions: ReactNode, status: SaveStatus, body: ReactNode) => ReactNode;
    client: ApiClient;
    scope: number;
    id: string;
    tab: Tab;
    onTab: (t: Tab) => void;
    readOnly: boolean;
    onDirty: (dirty: boolean) => void;
}) {
    const load = useCallback((signal: AbortSignal) => project(client, id, signal), [client, id]);
    const resource = useResource(JSON.stringify([scope, id]), load, !!id);
    if (!id)
        return <div className="empty">기획할 프로젝트를 선택하세요.</div>;
    return <ResourcePanel resource={resource}>{value => <StudioEditor key={`${scope}:${id}`} client={client} scope={scope} initial={value} restricted={restricted} tab={tab} onTab={onTab} readOnly={readOnly} onDirty={onDirty} renderFrame={renderFrame}/>}</ResourcePanel>;
}
export function StudioPage({ client, scope, initialProjectId, readOnly = false, onDirty, roundMeta, roundRevision = 0, onProjects }: {
    onProjects: () => void;
    client: ApiClient;
    scope: number;
    initialProjectId?: string;
    readOnly?: boolean;
    onDirty: (dirty: boolean) => void;
    roundMeta?: RoundMeta;
    roundRevision?: number;
}) {
    const [formatDialog, setFormatDialog] = useState(false), [referencesOpen, setReferencesOpen] = useState(true);
    const [tab, setTab] = useState<Tab>('setup'), [selected, setSelected] = useState(initialProjectId ?? ''), [dirty, setDirty] = useState(false);
    const projects = useParsedApi(client, '/projects?limit=20', scope,parseProjectSummaries);
    const list = projects.data ?? [];
    const id = selected || (list[0]?.projectId ?? '');
    const selectedRow = list.find(v => v.projectId === id);
    const suggestion = selectedRow?.topic;
    const markDirty = useCallback((value: boolean) => { setDirty(value); onDirty(value); }, [onDirty]);
    const renderFrame = (actions: ReactNode, status: SaveStatus, body: ReactNode) => <div className={`studio23 studio-tab-${tab}`}><WorkspaceHeading title={selectedRow?.title ?? '기획·편집'} description={`${suggestion?.name ?? '트렌드'} · ${selectedRow?.status === 'REVIEW' ? '검토 중' : selectedRow?.status === 'DONE' ? '완료' : '진행 중'}`} eyebrow={<span className="studio-breadcrumb">내 작업실 / 기획·편집</span>}><div className="studio-action-stack"><div className="editor-actions23"><ResourcePanel resource={projects}>{items => <label><span className="sr">프로젝트 선택</span><Select aria-label="프로젝트 선택" appearance="compact" value={id} onChange={e => { if (!dirty || window.confirm('저장하지 않은 변경을 버리고 프로젝트를 이동할까요?'))
        setSelected(e.target.value); }}>{id && !items.some(p => p.projectId === id) && <option value={id}>선택한 프로젝트</option>}{items.length ? items.map(p => <option key={p.projectId} value={p.projectId}>{p.title}</option>) : <option value="">프로젝트 없음</option>}</Select></label>}</ResourcePanel>{actions}</div><div className={`studio-save-status is-${status.kind}`} role="status" aria-live="polite"><span aria-hidden="true" className="save-state-icon">{status.kind === 'saved' ? '✓' : status.kind === 'error' ? '!' : ''}</span><span>{status.message}</span></div></div></WorkspaceHeading><div className="studio-navigation"><div className="tabs23 studio-tabs">{tabs.map(([key, label]) => <button className={tab === key ? 'active' : ''} key={key} aria-pressed={tab === key} onClick={() => setTab(key)}>{label}</button>)}</div><div className="studio-secondary-actions"><Button variant="ghost" size="small" onClick={onProjects}>프로젝트 관리 ↗</Button><Button variant="ghost" size="small" onClick={() => setReferencesOpen(v => !v)}>{referencesOpen ? '참고 자료 접기' : '참고 자료 열기'}</Button><Button size="small" disabled={!suggestion} onClick={() => setFormatDialog(true)}>다른 기획 유형으로 새 프로젝트</Button></div></div><div className={`editor-grid23 ${referencesOpen ? '' : 'no-ref23'}`}><div className="studio-editor-main">{body}</div>{referencesOpen && <aside className="editor-refs23">{id && <StudioReferencePanel key={id} client={client} scope={scope} projectId={id} readOnly={readOnly} topic={suggestion} meta={roundMeta} revision={roundRevision}/>}</aside>}</div></div>;
    return <>{id ? <SelectedProject restricted={!roundMeta || roundMeta.restricted} key={id} client={client} scope={scope} id={id} tab={tab} onTab={setTab} readOnly={readOnly} onDirty={markDirty} renderFrame={renderFrame}/> : renderFrame(null, { kind: 'dirty', message: '프로젝트를 선택하세요.' }, <div className="empty">기획할 프로젝트가 없습니다.</div>)}{formatDialog && suggestion && <CreateProjectDialog client={client} scope={scope} topic={suggestion} variant="format" initialTitle={`${suggestion.name} 새 기획`} initialFormat={Object.keys(formats).find(v => v !== selectedRow?.format) ?? 'SHORTS'} readOnly={readOnly} onClose={() => setFormatDialog(false)} onCreated={next => { if (dirty && !window.confirm('현재 초안의 저장하지 않은 변경을 버리고 새 프로젝트를 열까요?')) {
        setFormatDialog(false);
        projects.retry();
        return;
    } setSelected(next); projects.retry(); setFormatDialog(false); }}/>}</>;
}
