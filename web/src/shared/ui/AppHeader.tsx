import { Button } from './Button';
import { useRef, useState } from 'react';
import type { Suggestion } from './SearchSuggestions';
import { HeaderSearch } from './HeaderSearch';
import { BrandLogo } from './BrandLogo';
export interface HeaderProps {
    unreadCount?: number | null;
    onNotifications?: () => void;
    suggest: (q: string, category: string, signal: AbortSignal) => Promise<Suggestion[]>;
    onTopic: (id: string) => void;
    page: string;
    searchContext: string;
    query: string;
    category: string;
    categories: Record<string, string>;
    authenticated: boolean;
    checking: boolean;
    logoutPending: boolean;
    onNavigate: (page: 'discover' | 'categories' | 'pricing' | 'studio' | 'dashboard' | 'account' | 'credits') => void;
    onSearch: (query: string, category: string) => void;
    onAuth: () => void;
}
export function AppHeader({ unreadCount, onNotifications, suggest, onTopic, page, searchContext, query, category, categories, authenticated, checking, logoutPending, onNavigate, onSearch, onAuth }: HeaderProps) {
    const [accountOpen, setAccountOpen] = useState(false);
    const accountTrigger=useRef<HTMLButtonElement>(null);
    // 분야별 목록은 분야 탐색, 전체 목록과 일반 상세는 트렌드 탐색에 속한다.
    const categoryActive = page === 'categories' || (page === 'trend-list' && !!category);
    const trendActive = !categoryActive && ['discover', 'detail', 'trend-list'].includes(page);
    return <header className="topbar"><div className="topinner"><button className="brand" aria-label="LUFILT 홈" onClick={() => onNavigate('discover')}><BrandLogo /></button><nav className="topnav" aria-label="주 메뉴">
        <button type="button" className={trendActive ? 'selected' : ''} aria-current={trendActive ? (page === 'discover' ? 'page' : 'location') : undefined} onClick={() => onNavigate('discover')}>트렌드 탐색</button>
        <button type="button" className={categoryActive ? 'selected' : ''} aria-current={categoryActive ? (page === 'categories' ? 'page' : 'location') : undefined} onClick={() => onNavigate('categories')}>분야 탐색</button>
        <button type="button" className={page === 'pricing' ? 'selected' : ''} aria-current={page === 'pricing' ? 'page' : undefined} onClick={() => onNavigate('pricing')}>서비스 안내</button>
    </nav>
 <HeaderSearch key={searchContext} query={query} category={category} categories={categories} suggest={suggest} onSearch={onSearch} onTopic={onTopic}/>
 <div className="topright"><button className={`header-studio38 ${page === 'studio' ? 'selected' : ''}`} onClick={() => onNavigate('studio')}>Studio</button><Button className="mobile-about24" onClick={() => onNavigate('pricing')}>서비스 안내</Button><div className="account-wrap31" onBlur={e=>{if(!e.currentTarget.contains(e.relatedTarget))setAccountOpen(false);}} onKeyDown={e=>{if(e.key==='Escape'&&accountOpen){e.preventDefault();setAccountOpen(false);accountTrigger.current?.focus();}}}><button ref={accountTrigger} className="account-work27 account-trigger31" id="topWorkspace" aria-expanded={accountOpen&&authenticated} aria-controls={accountOpen&&authenticated?'accountMenu31':undefined} onClick={() => authenticated ? setAccountOpen(v => !v) : onNavigate('dashboard')}>내 작업실 <span className="account-chevron31">⌄</span></button>{accountOpen && authenticated && <div className="account-menu31" id="accountMenu31"><div className="account-menu-head"><b>내 작업실</b></div>{([['dashboard', '대시보드'], ['account', '회원 정보'], ['credits', '크레딧']] as const).map(([key, label]) => <button key={key} onClick={() => { setAccountOpen(false); onNavigate(key); }}>{label}<span>›</span></button>)}{onNotifications && <button onClick={() => { setAccountOpen(false); onNotifications(); }}>알림함 <span>{unreadCount == null ? '›' : `${unreadCount}건`}</span></button>}<button className="logout31" disabled={logoutPending} onClick={() => { setAccountOpen(false); onAuth(); }}>로그아웃</button></div>}</div>{!authenticated && <Button className="auth-trigger" id="authBtn" disabled={checking || logoutPending} onClick={onAuth}>로그인</Button>}</div></div></header>;
}
