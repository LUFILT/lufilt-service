import type {MouseEvent} from 'react';
import {BrandLogo} from './BrandLogo';
import type {Page} from '../routing/routes';

const links = [ ['discover','/','트렌드 탐색'], ['categories','/categories','분야 탐색'], ['pricing','/pricing','서비스 안내'], ['terms','/terms','이용약관'], ['privacy','/privacy','개인정보 처리방침'] ] as const;
export function PublicFooter({onNavigate}:{onNavigate:(page:Page)=>void}) {
 const open=(event:MouseEvent<HTMLAnchorElement>,page:Page)=>{
   // Preserve native open-in-new-tab behavior; normal clicks use SPA routing.
   if(event.button!==0||event.metaKey||event.ctrlKey||event.shiftKey||event.altKey)return;
   event.preventDefault();onNavigate(page);
 };
 return <footer className="public-footer"><div className="public-footer-inner"><div className="public-footer-brand"><a href="/" aria-label="LUFILT 홈" onClick={e=>open(e,'discover')}><BrandLogo/></a><p>트렌드 탐색과 콘텐츠 기획을 위한 데이터 플랫폼</p></div><nav aria-label="서비스 정보">{links.map(([page,href,label])=><a key={page} href={href} onClick={e=>open(e,page)}>{label}</a>)}</nav><p className="public-footer-copy">© {new Date().getFullYear()} LUFILT</p></div></footer>;
}
