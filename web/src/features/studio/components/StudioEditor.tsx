import { Input } from '../../../shared/ui/FormControl';
import { Button } from '../../../shared/ui/Button';
import { useGeneration } from '../hooks/useGeneration';
import { GenerationPanel } from './GenerationPanel';
import { exportMarkdown, downloadMarkdown } from '../markdown';
import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { ApiClient } from '../../../shared/api/client';
import { useMutation } from '../../../shared/hooks/useMutation';
import { Modal } from '../../../shared/ui/Modal';
import { project, patchProject, saveVersion, restoreVersion, parseProjectResponse, applyResult, type ProjectRef } from '../api';
import { validateDraft } from '../draft';
import { SetupFields, StrategyFields } from './DraftFields';
import { ChannelProfileDialog } from './ChannelProfileDialog';
import { VersionList } from './VersionList';
export type Tab = 'setup' | 'ideas' | 'board' | 'review';
export type SaveStatus = {
    kind: 'preview' | 'saving' | 'dirty' | 'saved' | 'error';
    message: string;
};
export function StudioEditor({ client, scope, initial, tab, onTab, readOnly, onDirty, renderFrame, restricted = true }: {
    restricted?: boolean;
    renderFrame?: (actions: ReactNode, status: SaveStatus, body: ReactNode) => ReactNode;
    client: ApiClient;
    scope: number;
    initial: ProjectRef;
    tab: Tab;
    onTab: (tab: Tab) => void;
    readOnly: boolean;
    onDirty: (dirty: boolean) => void;
}) {
    const [base, setBase] = useState(initial), [draft, setDraft] = useState(initial.draft), [dialog, setDialog] = useState<'channel' | 'version' | 'restore' | 'apply' | null>(null), [memo, setMemo] = useState(''), [target, setTarget] = useState(''), [candidate, setCandidate] = useState<{
        id: string;
        no?: number;
    } | null>(null), [versionRevision, setVersionRevision] = useState(0), [notice, setNotice] = useState(''), [conflictHeld, setConflictHeld] = useState(false), [conflictVisible, setConflictVisible] = useState(true);
    const archivedConflict = useRef(false);
    const generation = useGeneration(client, scope, initial.projectId, readOnly);
    const autoApplied = useRef('');
    const exportTask = useMutation(client, scope);
    const restrictedNow = useRef(restricted);
    restrictedNow.current = restricted;
    const mutation = useMutation(client, scope);
    const dirty = JSON.stringify(base.draft) !== JSON.stringify(draft);
    const conflict = conflictHeld || mutation.code === 'EDIT_CONFLICT';
    useEffect(() => { if (mutation.code === 'EDIT_CONFLICT') {
        if (generation.freshScript)
            autoApplied.current = generation.freshScript;
        setConflictHeld(true);
        setConflictVisible(true);
        setDialog(null);
    } }, [mutation.code, generation.freshScript]);
    let invalid = '';
    try {
        validateDraft(draft);
    }
    catch (e) {
        invalid = e instanceof Error ? e.message : '초안 형식 오류';
    }
    const accept = useCallback((next: ProjectRef) => { setBase(next); setDraft(next.draft); setNotice('저장했습니다.'); }, []);
    const { run: runMutation, blocked: mutationBlocked } = mutation;
    const update = (next: Record<string, unknown>) => { setDraft(next); setNotice(''); };
    const save = useCallback(() => { if (readOnly || generation.busy || !dirty || invalid || mutationBlocked || conflict || !base.etag)
        return; void runMutation(() => patchProject(client, base.projectId, base.etag ?? '', { draft: validateDraft(draft) }), accept); }, [readOnly, generation.busy, dirty, invalid, mutationBlocked, conflict, base.projectId, base.etag, runMutation, client, draft, accept]);
    // 저장되지 않은 편집을 이동/새로고침으로 잃지 않도록 상위 라우터에도 상태를 알린다.
    useEffect(() => { onDirty(dirty || mutation.busy); return () => onDirty(false); }, [dirty, mutation.busy, onDirty]);
    useEffect(() => { if (!dirty || readOnly)
        return; const warn = (e: BeforeUnloadEvent) => { e.preventDefault(); e.returnValue = ''; }; window.addEventListener('beforeunload', warn); return () => window.removeEventListener('beforeunload', warn); }, [dirty, readOnly]);
    // 자동 저장은 변경이 멈춘 후 한 번만 실행한다. 실패 후에는 사용자가 재시도한다.
    useEffect(() => { if (readOnly || generation.busy || !dirty || invalid || mutation.blocked || mutation.error || conflict || dialog || !base.etag)
        return; const timer = window.setTimeout(save, 1200); return () => window.clearTimeout(timer); }, [save, readOnly, generation.busy, dirty, invalid, mutation.blocked, mutation.error, dialog, conflict, base.etag]);
    const disabled = mutation.busy || conflict || generation.busy || generation.cancelBusy;
    const finishVersion = () => { setVersionRevision(v => v + 1); setDialog(null); setNotice('버전을 저장했습니다.'); };
    const saveSnapshot = () => { if (readOnly || invalid || mutation.blocked || dirty || !base.etag)
        return; const etag = base.etag; void mutation.run(() => saveVersion(client, base.projectId, memo, etag), finishVersion); };
    const resolve = (keep: boolean) => { if (readOnly || mutation.blocked || keep && invalid)
        return; void mutation.run(async () => { if (keep && !archivedConflict.current) {
        await saveVersion(client, base.projectId, '저장 충돌 · 내 변경 보관본', null, validateDraft(draft));
        archivedConflict.current = true;
    } return project(client, base.projectId); }, next => { accept(next); archivedConflict.current = false; setConflictHeld(false); setDialog(null); setVersionRevision(v => v + 1); setNotice(keep ? '내 변경을 별도 버전으로 보관했습니다.' : '최신 버전을 불러왔습니다.'); }); };
    const confirmRestore = () => { if (readOnly || dirty || !base.etag)
        return; void mutation.run(() => restoreVersion(client, base.projectId, target, base.etag ?? ''), next => { accept(next); setDialog(null); setVersionRevision(v => v + 1); setNotice('버전을 복원했습니다.'); }); };
    const confirmApply = () => { if (readOnly || restricted || dirty || !base.etag || !candidate || generation.busy)
        return; void mutation.run(async () => parseProjectResponse(await applyResult(client, base.projectId, candidate.id, candidate.no, base.etag ?? ''), base.projectId), next => { accept(next); setDialog(null); setVersionRevision(v => v + 1); onTab('board'); }); };
    // 새 대본 생성 완료 후에만 자동 적용한다. 저장 충돌이나 미저장 변경은 기존 초안을 보존한다.
    useEffect(() => { const id = generation.freshScript; if (!id || autoApplied.current === id || generation.busy || generation.cancelBusy || readOnly || restricted || dirty || conflict || mutation.error || mutation.blocked || dialog || !base.etag)
        return; autoApplied.current = id; void runMutation(async () => parseProjectResponse(await applyResult(client, base.projectId, id, undefined, base.etag ?? ''), base.projectId), next => { accept(next); setVersionRevision(v => v + 1); onTab('board'); }); }, [generation.freshScript, generation.busy, generation.cancelBusy, readOnly, restricted, dirty, conflict, mutation.blocked, mutation.error, dialog, base.etag, base.projectId, client, runMutation, accept, onTab]);
    const openApply = (id: string, no?: number) => { if (readOnly || restricted || dirty || generation.busy) {
        setNotice('초안을 먼저 저장하고 생성이 끝난 뒤 적용해 주세요.');
        return;
    } setCandidate({ id, no }); setDialog('apply'); };
    const value = { ...base, draft };
    const checks = Array.isArray(draft.checks) ? draft.checks : [];
    // 저장 성공, 변경 중, 실패를 구분한다. 서버 성공 전에는 저장 완료를 표시하지 않는다.
    const status: SaveStatus = readOnly ? { kind: 'preview', message: '시연 편집 · 서버 저장 불가' } : conflict ? { kind: 'error', message: '편집 충돌 · 저장 필요' } : mutation.busy ? { kind: 'saving', message: '저장 중…' } : mutation.error || invalid ? { kind: 'error', message: '저장 확인 필요' } : dirty ? { kind: 'dirty', message: '저장하지 않은 변경 있음' } : { kind: 'saved', message: notice || `저장된 초안 · v${base.version}` };
    const actions = <div className="toolbar"><Button variant="soft" disabled={readOnly || generation.busy || !dirty || !!invalid || mutation.blocked || conflict || !base.etag} onClick={save}>초안 저장</Button><Button variant="soft" disabled={readOnly || dirty || disabled || mutation.blocked || !base.etag} onClick={() => { setMemo(''); setDialog('version'); }}>버전 저장</Button><Button disabled={exportTask.blocked || mutation.busy} onClick={() => void exportTask.run(() => exportMarkdown(client, value, () => restricted || restrictedNow.current, readOnly), content => downloadMarkdown(base.title, content))}>내보내기</Button></div>;
    const body = <>{generation.busy && tab !== 'ideas' && tab !== 'board' && <div className="status-banner" role="status">AI 생성 진행 중 <Button size="small" disabled={!generation.requestId || generation.cancelBusy} onClick={() => void generation.cancel()}>생성 취소</Button></div>}{exportTask.error && <p className="status-banner" role="alert">{exportTask.error}</p>}{invalid && <p className="status-banner" role="alert">{invalid}</p>}{mutation.error && !conflict && <p className="status-banner" role="alert">{mutation.error}</p>}{tab === 'setup' ? <SetupFields draft={draft} format={base.format} disabled={disabled} onChange={update} onChannel={() => setDialog('channel')} onNext={() => onTab('ideas')}/> : tab === 'ideas' ? <GenerationPanel generation={generation} value={value} disabled={disabled || !!invalid} readOnly={readOnly} restricted={restricted} onSelect={(id, no) => update({ ...draft, selected: { ideaRequestId: id, candidateNo: no } })} onApply={openApply} onManual={() => onTab('board')}/> : tab === 'board' ? <><StrategyFields draft={draft} disabled={disabled} onChange={update}/><GenerationPanel board generation={generation} value={value} disabled={disabled || !!invalid} readOnly={readOnly} restricted={restricted} onSelect={(id, no) => update({ ...draft, selected: { ideaRequestId: id, candidateNo: no } })} onApply={openApply} onManual={() => onTab('board')}/></> : <div className="editor-panel23"><h2>검토·버전</h2><fieldset className="editor-fieldset" disabled={disabled}>{['기획 목표 확인', '근거 확인', '표현 검토', '최종 검토'].map((label, i) => <label className="editor-check" key={label}><input type="checkbox" checked={checks[i] === true} onChange={e => update({ ...draft, checks: Array.from({ length: 4 }, (_, j) => j === i ? e.target.checked : checks[j] === true) })}/> {label}</label>)}</fieldset><h2>저장한 버전</h2><VersionList client={client} scope={scope} id={base.projectId} refresh={versionRevision} disabled={readOnly || dirty || disabled || mutation.blocked} onRestore={id => { setTarget(id); setDialog('restore'); }}/></div>}</>;
    return <>{renderFrame ? renderFrame(actions, status, body) : <><div className="editor-panel23 editor-savebar" role="region" aria-label="초안 저장"><p className="small muted" role="status">{status.message}</p>{actions}</div>{body}</>}

 {dialog === 'channel' && !conflict && <ChannelProfileDialog client={client} scope={scope} readOnly={readOnly} onClose={() => setDialog(null)}/>}
 {dialog === 'version' && !conflict && <Modal title="버전 저장" busy={mutation.busy} onClose={() => setDialog(null)}><form onSubmit={e => { e.preventDefault(); saveSnapshot(); }}><label><span className="field-label">버전 메모 (최대 60자)</span><Input maxLength={60} value={memo} onChange={e => setMemo(e.target.value)}/></label>{mutation.error && <p role="alert">{mutation.error}</p>}<div className="modal-actions"><Button type="button" disabled={mutation.busy} onClick={() => setDialog(null)}>취소</Button><Button variant="primary" disabled={mutation.blocked}>저장</Button></div></form></Modal>}
 {dialog === 'restore' && !conflict && <Modal title="버전 복원" busy={mutation.busy} onClose={() => setDialog(null)}><p>현재 초안을 별도 버전으로 보관한 뒤 선택한 버전으로 되돌립니다.</p>{mutation.error && <p role="alert">{mutation.error}</p>}<div className="modal-actions"><Button disabled={mutation.busy} onClick={() => setDialog(null)}>취소</Button><Button variant="primary" disabled={mutation.blocked} onClick={confirmRestore}>복원</Button></div></Modal>}
 {dialog === 'apply' && !conflict && <Modal title="전략 후보 적용" busy={mutation.busy} onClose={() => setDialog(null)}><p>기존 전략과 대본을 교체합니다. 서버에서 기존 전략을 별도 버전으로 보관합니다.</p>{mutation.error && <p role="alert">{mutation.error}</p>}<div className="modal-actions"><Button disabled={mutation.busy} onClick={() => setDialog(null)}>취소</Button><Button variant="primary" disabled={mutation.blocked} onClick={confirmApply}>적용</Button></div></Modal>}
 {conflict && !conflictVisible && <Button onClick={() => setConflictVisible(true)}>저장 충돌 해결</Button>}{conflict && conflictVisible && <Modal title="저장 충돌" busy={mutation.busy} onClose={() => setConflictVisible(false)}><p>다른 곳에서 수정된 프로젝트입니다. 기존 초안을 덮어쓰지 않고 내 변경을 보관하거나 최신 버전을 확인할 수 있습니다.</p>{mutation.error && <p role="alert">{mutation.error}</p>}<div className="modal-actions"><Button disabled={mutation.busy} onClick={() => { if (window.confirm('저장하지 않은 변경을 버리고 최신 버전을 불러올까요?'))
        resolve(false); }}>최신 버전 불러오기</Button><Button variant="primary" disabled={mutation.blocked || !!invalid} onClick={() => resolve(true)}>내 변경 따로 보관</Button></div></Modal>}
 </>;
}
