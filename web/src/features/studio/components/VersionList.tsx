import { useCallback } from 'react';
import { ApiClient, object, list, text } from '../../../shared/api/client';
import { useResource } from '../../../shared/hooks/useResource';
import { ResourcePanel } from '../../../shared/ui/ResourcePanel';
import { Button } from '../../../shared/ui/Button';
export function VersionList({ client, scope, id, refresh, disabled, onRestore }: {
    client: ApiClient;
    scope: number;
    id: string;
    refresh: number;
    disabled: boolean;
    onRestore: (id: string) => void;
}) {
    const load = useCallback(async (signal: AbortSignal) => list(object(await client.json(`/projects/${encodeURIComponent(id)}/versions`, { auth: true, workspace: true, signal })).items).map(raw => { const row = object(raw); return { versionId: text(row.versionId), memo: typeof row.memo === 'string' ? row.memo : typeof row.kind === 'string' ? row.kind : '저장 버전', createdAt: text(row.createdAt) }; }), [client, id]);
    const resource = useResource(JSON.stringify([scope, id, refresh]), load);
    return <ResourcePanel resource={resource}>{items => items.length ? <ul className="history-list">{items.map(v => <li className="row23" key={v.versionId}><div><b>{v.memo}</b><p className="small muted">{v.createdAt}</p></div><Button size="small" disabled={disabled} onClick={() => onRestore(v.versionId)}>복원</Button></li>)}</ul> : <p className="empty">저장한 버전이 없습니다.</p>}</ResourcePanel>;
}
