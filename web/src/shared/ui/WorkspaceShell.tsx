import { Button } from './Button';
import { NavigationIcon } from './NavigationIcon';
import { useState, type ReactNode } from 'react';
import type { WorkspacePage } from '../routing/routes';
export const workspaceLabels: Record<WorkspacePage, string> = { dashboard: '대시보드', monitor: '모니터링', projects: '프로젝트 관리', studio: '기획·편집', credits: '크레딧', account: '계정 설정' };
const links: WorkspacePage[] = ['dashboard', 'monitor', 'studio', 'projects', 'credits', 'account'];
export function WorkspaceShell({ page, onNavigate, children, creditBalance, watchCount }: {
    creditBalance: number | null;
    watchCount: number | null;
    page: WorkspacePage;
    onNavigate: (page: WorkspacePage | 'discover') => void;
    children: ReactNode;
}) { const [collapsed, setCollapsed] = useState(false); const compact = page === 'studio' && collapsed; return <><div className={`workspace-shell${compact ? ' studio-shell-compact' : ''}`}><aside id="workspace-desktop-nav" className="workspace-nav" aria-label="내 작업실 메뉴">{compact?<Button variant="ghost" size="small" aria-label="작업실 메뉴 열기" aria-expanded={false} onClick={()=>setCollapsed(false)}>→</Button>:<><div className="work-label">내 작업실</div>{links.map(p => <button key={p} className={`wnav ${page === p ? 'active selected' : ''}`} aria-current={page === p ? 'page' : undefined} onClick={() => onNavigate(p)}><span className="navglyph"><NavigationIcon name={p}/></span>{workspaceLabels[p]}{p === 'monitor' && watchCount !== null && <b>{watchCount}</b>}</button>)}<div className="wsep"/><button className="wnav" onClick={() => onNavigate('discover')}>← 트렌드 탐색으로</button><button className="credit-chip" onClick={() => onNavigate('credits')}>크레딧 <b className="num">{creditBalance ?? '—'}</b></button>{page==='studio'&&<Button variant="ghost" size="small" aria-expanded={true} onClick={()=>setCollapsed(true)}>작업실 메뉴 접기</Button>}</>}</aside><main id="main-content" tabIndex={-1} className="workspace-content">{children}</main></div><nav className="workspace-mobile-nav" aria-label="작업실 메뉴">{links.filter(p => p !== 'account').map(p => <button key={p} className={page === p ? 'active selected' : ''} aria-current={page === p ? 'page' : undefined} onClick={() => onNavigate(p)}><b><NavigationIcon name={p}/></b>{workspaceLabels[p]}</button>)}</nav></>; }
export function WorkspaceHeading({ title, description, children, eyebrow }: {
    title: string;
    description?: string;
    eyebrow?: ReactNode;
    children?: ReactNode;
}) { return <header className="workspace-heading"><div><div className="ws-crumb">{eyebrow??'내 작업실'}</div><h1 className="signal-title">{title}</h1>{description && <p>{description}</p>}</div>{children}</header>; }
