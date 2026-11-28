import {useEffect,useId,useLayoutEffect,useRef,type ReactNode} from 'react';
let scrollLocks=0;
let originalOverflow='';
function lockScroll(){
 if(scrollLocks++===0){originalOverflow=document.body.style.overflow;document.body.style.overflow='hidden';}
 return()=>{if(--scrollLocks===0)document.body.style.overflow=originalOverflow;};
}
const focusable='button:not([disabled]), a[href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex="0"]';
export function Modal({title,onClose,children,busy=false,wide=false,className,suspended=false}:{title:string;onClose:()=>void;children:ReactNode;busy?:boolean;wide?:boolean;className?:string;suspended?:boolean}){
 const panel=useRef<HTMLElement>(null);const suspendedFocus=useRef<HTMLElement|null>(null);const titleId=useId();
 useEffect(()=>{const unlock=lockScroll();const previous=document.activeElement;const node=panel.current;(node?.querySelector<HTMLElement>(focusable)??node)?.focus();return()=>{unlock();if((previous instanceof HTMLElement||previous instanceof SVGElement)&&previous.isConnected)previous.focus();};},[]);
 useLayoutEffect(()=>{
  const node=panel.current;if(!node)return;
  if(suspended){const current=document.activeElement;if(current instanceof HTMLElement&&node.contains(current))suspendedFocus.current=current;node.inert=true;}
  else{node.inert=false;if(suspendedFocus.current?.isConnected)suspendedFocus.current.focus();suspendedFocus.current=null;}
 },[suspended]);
 return <div className="backdrop" onMouseDown={e=>{if(e.target===e.currentTarget&&!busy&&!suspended)onClose();}}><section ref={panel} tabIndex={-1} className={`modal${wide?' modal-wide':''}${className?' '+className:''}`} role="dialog" aria-modal={!suspended} aria-hidden={suspended||undefined} aria-labelledby={titleId} onKeyDown={e=>{
  if(suspended)return;
  if(e.key==='Escape'&&!busy){e.preventDefault();onClose();}
  if(e.key!=='Tab')return;const nodes=Array.from(panel.current?.querySelectorAll<HTMLElement>(focusable)??[]).filter(n=>n.getClientRects().length>0);const first=nodes[0],last=nodes[nodes.length-1];if(!first||!last){e.preventDefault();panel.current?.focus();return;}if(!panel.current?.contains(document.activeElement)||document.activeElement===panel.current){e.preventDefault();(e.shiftKey?last:first).focus();}else if(e.shiftKey&&document.activeElement===first){e.preventDefault();last.focus();}else if(!e.shiftKey&&document.activeElement===last){e.preventDefault();first.focus();}
 }}><header className="modal-head"><h2 id={titleId}>{title}</h2><button className="iconbtn" aria-label="닫기" disabled={busy} onClick={onClose}>×</button></header>{children}</section></div>;
}
