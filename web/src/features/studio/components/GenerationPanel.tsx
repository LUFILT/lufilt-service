import { Button } from '../../../shared/ui/Button';
import { useState } from 'react';
import { record, stringValue } from '../draft';
import { ideaCommand, scriptCommand, type ProjectRef } from '../api';
import { generationInput, regeneration, running } from '../generation';
import type { useGeneration } from '../hooks/useGeneration';
const labels = { RESERVED: '예약됨', STREAMING: '생성 중', SUCCEEDED: '완료', FAILED: '실패', CANCELLED: '취소', EXPIRED: '만료' };
type Props = {
    generation: ReturnType<typeof useGeneration>;
    value: ProjectRef;
    readOnly: boolean;
    disabled: boolean;
    restricted: boolean;
    onApply: (id: string, no?: number) => void;
    onSelect: (id: string, no: number) => void;
    onManual: () => void;
    board?: boolean;
};
export function GenerationPanel({ generation: g, value, readOnly, disabled, restricted, onApply, onSelect, onManual, board = false }: Props) {
    const [inputError, setInputError] = useState('');
    const selected = record(value.draft.selected);
    const result = g.result;
    const latestIdea = g.history.find(r => r.feature === 'CONTENT_IDEA');
    const latestScript = g.history.find(r => r.feature === 'SCRIPT');
    const shown = result?.feature === 'CONTENT_IDEA' ? result : null;
    const candidates = shown && Array.isArray(shown.result.candidates) ? shown.result.candidates.map(record) : [];
    const canWrite = !readOnly && !disabled && !restricted && !g.blocked;
    const ideaCost = g.cost('CONTENT_IDEA'), scriptCost = g.cost('SCRIPT');
    const affordable = (cost: number | null) => g.pricingReady && cost !== null && g.available !== null && g.available >= cost;
    const chosen = shown?.requestId === selected.ideaRequestId && typeof selected.candidateNo === 'number' && candidates.some(c => c.no === selected.candidateNo);
    const scriptReady = result?.feature === 'SCRIPT' && result.status === 'SUCCEEDED' && !!result.result.script;
    const launch = (feature: 'CONTENT_IDEA' | 'SCRIPT', again = false) => { if (!canWrite || !affordable(feature === 'CONTENT_IDEA' ? ideaCost : scriptCost))
        return; setInputError(''); try {
        const input = generationInput(value.draft, value.format);
        if (feature === 'CONTENT_IDEA') {
            g.start(regeneration(ideaCommand(value.projectId, input), again ? latestIdea?.requestId ?? null : null));
            return;
        }
        const id = stringValue(selected.ideaRequestId), no = selected.candidateNo;
        if (!id || typeof no !== 'number' || ![1, 2, 3].includes(no))
            throw new Error('전략 후보를 선택해 주세요.');
        if (!window.confirm('대본 생성이 완료되면 기존 전략과 대본을 교체합니다. 진행하시겠습니까?'))
            return;
        g.start(regeneration(scriptCommand(id, no, input), again ? latestScript?.requestId ?? null : null));
    }
    catch (e) {
        setInputError(e instanceof Error ? e.message : '기획 설정을 확인해 주세요.');
    } };
    return <section className="editor-panel23 ideas39"><div className="heading23 generation-heading"><h2>{board ? '대본 생성' : '전략 후보'}</h2>{!board && <Button variant="studio" disabled={!canWrite || !affordable(ideaCost)} onClick={() => launch('CONTENT_IDEA', !!latestIdea)}>{latestIdea ? '다시 만들기' : '후보 3개 만들기'} · {ideaCost === null ? '가격 확인 중' : `${ideaCost}크레딧`}</Button>}</div>
 {readOnly ? <p className="small muted">시연 전용 · AI 생성 화면 미리보기</p> : restricted ? <p className="small muted">데이터 이용 정책상 현재 생성을 제한합니다.</p> : null}
 <div className="generation-summary"><div><span>사용 가능 크레딧</span><strong className="num">{g.available ?? '—'}</strong></div>{g.reserved != null && <div><span>서버 예약</span><strong className="num">{g.reserved}크레딧</strong></div>}{result?.chargedCredits != null && <div><span>실제 차감</span><strong className="num" aria-label={`실제 차감 ${result.chargedCredits}크레딧`}>{result.chargedCredits}크레딧</strong></div>}{result && <div className="generation-result" data-status={result.status} role="status"><span>생성 상태</span><strong>{labels[result.status]}</strong><small>검증된 결과 {result.completedCount}개{!running(result.status) && !Object.keys(result.result).length ? ' · 보관된 결과 없음' : ''}</small></div>}</div>{!g.pricingReady && <p className="small muted">가격과 잔액을 확인한 후 생성할 수 있습니다.</p>}{inputError && <p role="alert" className="status-banner">{inputError}</p>}{g.error && <p role="alert" className="status-banner">{g.error}</p>}
 {g.busy || g.loading ? <div role="status" className="row23"><span>{g.loading ? '생성 기록 확인 중…' : g.requestId ? '서버 생성 상태 확인 중…' : '요청 접수 확인 중…'} · {g.progress}개 확인</span>{g.requestId && <Button size="small" disabled={readOnly || g.cancelBusy || !!result && !running(result.status)} onClick={() => void g.cancel()}>생성 취소</Button>}</div> : null}
 {g.unknown && <div className="status-banner"><p>요청 접수 여부가 불명확합니다. 새 요청 대신 동일한 요청으로 확인합니다.</p><Button disabled={readOnly || restricted || g.busy || g.cancelBusy} onClick={g.retrySame}>동일 요청 다시 확인</Button></div>}
 {!g.busy && g.requestId && (!result || running(result.status)) && <div className="toolbar"><Button disabled={readOnly || g.loading} onClick={() => g.recover(g.requestId)}>결과 다시 확인</Button><Button disabled={readOnly || g.cancelBusy} onClick={() => void g.cancel()}>생성 취소</Button></div>}

 {g.delta && !restricted && g.busy && <pre className="fwork generation-delta" aria-label="생성 중 대본">{g.delta}</pre>}

 {!restricted && !board && candidates.length > 0 && shown && <div className="idea-list23">{candidates.map(c => { const no = c.no; if (typeof no !== 'number' || ![1, 2, 3].includes(no))
        return null; const active = selected.ideaRequestId === shown.requestId && selected.candidateNo === no; return <article className={`idea23${active ? ' active' : ''}`} key={no}><small className="candidate-index">{String(no).padStart(2, '0')} / {stringValue(c.angle)}</small><b>{stringValue(c.title)}</b><p>{stringValue(c.hook)}</p><small>{stringValue(c.summary)}</small><div className="candidate-actions"><Button size="small" disabled={disabled || g.busy} aria-pressed={active} onClick={() => onSelect(shown.requestId, no)}>{active ? '선택됨' : '후보 선택'}</Button><Button size="small" disabled={!canWrite || running(shown.status)} onClick={() => onApply(shown.requestId, no)}>대본 없이 적용</Button></div></article>; })}</div>}
 <div className="toolbar generation-actions">{!board && <Button onClick={onManual}>직접 작성</Button>}<Button variant="studio" disabled={!canWrite || !affordable(scriptCost) || (!board && !chosen) || !selected.ideaRequestId} onClick={() => launch('SCRIPT', board)}>{board ? '대본 다시 만들기' : '이 후보로 대본 만들기'} · {scriptCost === null ? '가격 확인 중' : `${scriptCost}크레딧`}</Button>{scriptReady && !restricted && <Button disabled={!canWrite} onClick={() => onApply(result.requestId)}>완료된 대본 적용</Button>}<Button size="small" disabled={g.busy || g.loading} onClick={g.refresh}>생성 기록 새로고침</Button></div>
 {g.history.length > 0 && <details className="advanced23"><summary>생성 기록</summary><ul className="history-list">{g.history.map(r => <li key={r.requestId} className="row23"><span>{r.feature === 'SCRIPT' ? '대본' : '전략 후보'} · {labels[r.status]} · {r.completedCount}개</span><Button size="small" disabled={g.busy || g.loading || g.cancelBusy || g.unknown || g.unresolved && r.requestId !== g.requestId} onClick={() => g.recover(r.requestId)}>결과 확인</Button></li>)}</ul></details>}
 </section>;
}
