import { useRef, useState } from 'react';
import { NavigationIcon } from './NavigationIcon';
import { SearchSuggestions, type Suggestion } from './SearchSuggestions';

interface SearchProps {
    query: string;
    category: string;
    categories: Record<string, string>;
    suggest: (q: string, category: string, signal: AbortSignal) => Promise<Suggestion[]>;
    onSearch: (query: string, category: string) => void;
    onTopic: (id: string) => void;
}

export function HeaderSearch({ query, category, categories, suggest, onSearch, onTopic }: SearchProps) {
    // 헤더의 임시 검색 조건은 메인 화면의 필터와 독립적으로 유지한다.
    const [input, setInput] = useState(query);
    const [scope, setScope] = useState(category);
    const [popup, setPopup] = useState<'scope' | 'suggestions' | null>(null);
    const scopeRef = useRef<HTMLButtonElement>(null);
    const inputRef = useRef<HTMLInputElement>(null);
    const showingSuggestions = popup === 'suggestions' && !!input.trim();
    const closeScope = () => { scopeRef.current?.focus(); setPopup(null); };
    return (
        <div className="header-search31" id="headerSearch31"
            onBlur={e => { if (!e.currentTarget.contains(e.relatedTarget)) setPopup(null); }}
            onKeyDown={e => {
                if (e.key === 'Escape' && popup) {
                    e.preventDefault();
                    if (popup === 'scope') closeScope();
                    else { inputRef.current?.focus(); setPopup(null); }
                }
            }}>
            <form className="header-search-form" id="searchLine" role="search" aria-label="트렌드 검색"
                onSubmit={e => { e.preventDefault(); setPopup(null); onSearch(input.trim(), scope); }}>
                <button ref={scopeRef} type="button" className="header-search-scope" id="scopeBtn"
                    aria-label={`검색 분야: ${categories[scope] ?? '전체 분야'}`}
                    aria-expanded={popup === 'scope'} aria-controls={popup === 'scope' ? 'live-scope' : undefined}
                    onClick={() => setPopup(previous => previous === 'scope' ? null : 'scope')}>
                    <span>{categories[scope] ?? '전체 분야'}</span>
                    <svg viewBox="0 0 16 16" width="14" height="14" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true"><path d="m4 6 4 4 4-4" strokeLinecap="round" strokeLinejoin="round"/></svg>
                </button>
                <input ref={inputRef} className="header-search-input" id="searchInput" aria-label="트렌드 검색어"
                    aria-controls={showingSuggestions ? 'header-suggestions' : undefined}
                    placeholder="키워드, 브랜드, 제품명 검색" autoComplete="off" maxLength={50} value={input}
                    onFocus={() => setPopup('suggestions')} onClick={() => setPopup('suggestions')}
                    onChange={e => { setInput(e.target.value); setPopup('suggestions'); }}/>
                <button type="submit" className="header-search-submit" id="searchBtn" aria-label="검색" title="검색">
                    <NavigationIcon name="search"/>
                </button>
            </form>
            {popup === 'scope' && <div className="scope-pop header-search-popover" id="live-scope">
                <div className="scope-head"><b>분야 선택</b><button type="button" className="iconbtn" aria-label="닫기" onClick={closeScope}>×</button></div>
                <div className="scope-columns"><div className="scope-column active-stage">
                    {Object.entries({ '': '전체 분야', ...categories }).map(([id, label]) => (
                        <button key={id || 'all'} type="button" className={`scope-row ${scope === id ? 'selected' : ''}`}
                            aria-pressed={scope === id} onClick={() => { setScope(id); closeScope(); }}>{label}</button>
                    ))}
                </div></div>
            </div>}
            {showingSuggestions && <SearchSuggestions input={input} category={scope} categories={categories} search={suggest}
                panelId="header-suggestions" keepPanel onSelect={row => { setInput(row.name); setPopup(null); onTopic(row.id); }}/>}
        </div>
    );
}
