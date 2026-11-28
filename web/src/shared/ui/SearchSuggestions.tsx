import { useEffect, useState, useCallback } from 'react';
import { useResource } from '../hooks/useResource';

export type Suggestion = { id: string; name: string; category: string };
interface Props {
    input: string;
    category: string;
    categories: Record<string, string>;
    search: (q: string, category: string, signal: AbortSignal) => Promise<Suggestion[]>;
    onSelect: (item: Suggestion) => void;
    panelId?: string;
    keepPanel?: boolean;
}
export function SearchSuggestions({ input, category, categories, search, onSelect, panelId, keepPanel = false }: Props) {
    const q = input.trim();
    const [debounced, setDebounced] = useState('');
    useEffect(() => {
        const timer = window.setTimeout(() => setDebounced(q), 300);
        return () => window.clearTimeout(timer);
    }, [q]);
    const load = useCallback((signal: AbortSignal) => search(debounced, category, signal), [search, debounced, category]);
    const ready = !!debounced && q === debounced;
    const result = useResource(JSON.stringify([debounced, category]), load, ready);
    // 헤더에서는 입력 중에도 팝업을 유지하고 이전 검색어의 결과는 숨긴다.
    if (!q || (!ready && !keepPanel)) return null;
    return <div className="scope-pop search-suggestions" id={panelId} aria-label="추천 키워드">
        {!ready || result.status === 'loading' ? <p className="small muted" role="status">검색 중…</p>
            : result.error ? <p className="small muted" role="status">추천 키워드를 불러오지 못했습니다.</p>
            : result.data?.length ? result.data.map(row => <button className="scope-row" type="button" key={row.id} onClick={() => onSelect(row)}>
                <b>{row.name}</b><small>{categories[row.category] ?? row.category}</small>
            </button>) : <p className="small muted" role="status">추천 키워드가 없습니다.</p>}
    </div>;
}
