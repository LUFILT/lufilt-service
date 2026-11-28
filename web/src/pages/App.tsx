import {useMonitorView} from '../features/monitor/hooks/useMonitorView';
import {PublicFooter} from '../shared/ui/PublicFooter';
import {LegalPage} from './LegalPage';
import { Button } from '../shared/ui/Button';
import {useScreenNotifications} from '../features/monitor/hooks/useScreenNotifications';
import {notificationText} from '../features/monitor/components/NotificationsPanel';
import {useCallback,useEffect,useRef,useState} from 'react';
import {ApiClient} from '../shared/api/client';
import {AsyncState} from '../shared/ui/AsyncState';
import {AppHeader} from '../shared/ui/AppHeader';
import {WorkspaceRoute} from './WorkspaceRoute';
import {WorkspaceLayout} from './WorkspaceLayout';
import {useRoute} from '../shared/routing/useRoute';
import {isWorkspace,defaultFilters,routeHref,type Page,type Route} from '../shared/routing/routes';
import {useSession} from '../features/auth/hooks/useSession';
import {LoginDialog} from '../features/auth/components/LoginDialog';
import {readMailLink} from '../features/auth/credentials';
import {PublicTrends} from './PublicTrends';
import {useCategories} from '../features/trend/hooks/useCategories';
import {useCurrentRound} from '../features/trend/hooks/useCurrentRound';
import {StartProjectDialog} from '../features/projects/components/ProjectDialogs';
import type {Suggestion} from '../shared/ui/SearchSuggestions';
import {useWatchlist} from '../features/monitor/hooks/useWatchlist';
import {searchTopics} from '../features/trend/analysis';
import {ServicePage} from './ServicePage';

/**
 * Lufilt — Trend Intelligence Platform
 *
 * @author Lucium
 * @copyright 2026 Lucium
 */

export default function App({client,previewLogin}:{client:ApiClient;previewLogin?:()=>void}){
 const loginFromEvidence=useRef(false);const dirtyStudio=useRef(false);const markStudioDirty=useCallback((dirty:boolean)=>{dirtyStudio.current=dirty;},[]);const allowLeave=useCallback(()=>!dirtyStudio.current||window.confirm('저장되지 않은 변경이 있습니다. 이동하시겠습니까?'),[]);const {route,navigate,backFromDetail,backLabel}=useRoute(allowLeave);const [mailLink,setMailLink]=useState(()=>previewLogin?null:readMailLink(location.pathname,location.hash));const token=mailLink?.token??'';const hasLink=useRef(!!mailLink).current;const [consentRequired,setConsentRequired]=useState(()=>!previewLogin&&location.pathname==='/auth/done'&&new URLSearchParams(location.search).get('error')==='CONSENT_REQUIRED');
 const skipInitialRefresh=useRef(hasLink||consentRequired).current;
 const {session,checking,logoutPending,notice,logout}=useSession(client,skipInitialRefresh);const {tab:monitorTab,filters:monitorFilters,setTab:setMonitorTab,setFilters:changeMonitorFilters}=useMonitorView(session.revision);const [loginOpen,setLoginOpen]=useState(hasLink||consentRequired);const [dismissedRoute,setDismissedRoute]=useState('');const [startTopic,setStartTopic]=useState<Suggestion|null>(null);
 const current=useCurrentRound(client);const catalog=useCategories(client);const categories=Object.fromEntries((catalog.data??[]).map(c=>[c.categoryId,c.name]));const suggest=useCallback((q:string,category:string,signal:AbortSignal)=>searchTopics(client,q,category,signal),[client]);const watch=useWatchlist(client,session.authenticated,session.revision,!!previewLogin,()=>setLoginOpen(true));
 const notifications=useScreenNotifications(client,session.revision,session.authenticated,!!previewLogin,!current.snapshot||current.snapshot.meta.restricted);
 // 작업실 경로를 별도 값으로 보관해 WorkspaceShell에 유효한 페이지 타입만 전달한다.
 const workspacePage=isWorkspace(route.page)?route.page:null;
 const protectedPage=workspacePage!==null,blocked=protectedPage&&!session.authenticated;
 const go=(page:Page)=>{setDismissedRoute('');const next:Route={page,filters:{...defaultFilters}};if(routeHref(route)===routeHref(next))return true;const moved=navigate(next);if(moved)window.scrollTo(0,0);return moved;};
 useEffect(()=>{if(route.page==='auth-done'&&!checking){navigate({page:session.authenticated?'dashboard':'discover',filters:route.filters},true);if(!session.authenticated)setLoginOpen(true);}},[route,checking,session.authenticated,navigate]);
 // fragment 원문은 즉시 주소에서 지우고 메모리에만 유지한다. 확인 버튼 전에는 소비하지 않는다.
 useEffect(()=>{if(hasLink)history.replaceState(null,'',location.pathname.startsWith('/auth/')?'/':location.pathname+location.search);},[hasLink]);
 const close=()=>{setConsentRequired(false);loginFromEvidence.current=false;setStartTopic(null);setLoginOpen(false);setDismissedRoute(route.page);if(mailLink){setMailLink(null);}if(blocked)go('discover');};
 const showLogin=loginOpen||(!checking&&!logoutPending&&blocked&&dismissedRoute!==route.page);
 const leaveSession=()=>{if(go('discover'))void logout();};
 const workspace=workspacePage!==null&&session.authenticated&&session.workspaceId&&!checking?
  <WorkspaceLayout client={client} scope={session.revision} watchCount={watch.ready?watch.ids.length:null} key={session.revision} page={workspacePage} onNavigate={go}>
   <WorkspaceRoute page={workspacePage} client={client} scope={session.revision} readOnly={!!previewLogin} snapshot={current.snapshot} projectId={route.projectId} watch={watch} notifications={notifications} monitorTab={monitorTab} monitorFilters={monitorFilters} onMonitorTab={setMonitorTab} onMonitorFilters={changeMonitorFilters} go={go} navigate={navigate} filters={route.filters} onDirty={markStudioDirty} onLogout={leaveSession}/>
  </WorkspaceLayout>:null;
 return <><a className="skip-link" href="#main-content" onClick={e=>{e.preventDefault();const target=document.getElementById('main-content');target?.focus();target?.scrollIntoView({block:'start'});}}>본문 바로가기</a><AppHeader unreadCount={notifications.page.data?.meta.unreadCount??null} onNotifications={()=>{setMonitorTab('notifications');go('monitor');}} suggest={suggest} onTopic={id=>{if(current.snapshot)navigate({...route,page:'detail',topicId:id,roundAt:current.snapshot.meta.roundAt});}} page={route.page} searchContext={JSON.stringify([route.page,route.filters.q,route.filters.category])} query={route.page==='discover'||route.page==='trend-list'?route.filters.q:''} category={route.page==='discover'||route.page==='trend-list'?route.filters.category:''} categories={categories} authenticated={session.authenticated} checking={checking} logoutPending={logoutPending} onNavigate={go} onSearch={(q,category)=>{if(navigate({page:'trend-list',filters:{...defaultFilters,q,category,discovery:false,state:''}})!==false)window.scrollTo(0,0);}} onAuth={()=>{if(session.authenticated){if(go('discover'))void logout();}else setLoginOpen(true);}}/>{notifications.toast&&<div className="toast notification-toast" role="status"><div><b>{notifications.toast.topicName}</b><p>{notificationText(notifications.toast,false)}</p></div><Button size="small" onClick={()=>{setMonitorTab('notifications');if(go('monitor'))notifications.dismiss();}}>알림함</Button><Button size="small" aria-label="알림 닫기" onClick={notifications.dismiss}>×</Button></div>}{notice&&<div className="main"><div className="status-banner" role="alert">{notice}</div></div>}
 {!protectedPage&&<div className="public-content">{['discover','detail','trend-list','categories'].includes(route.page)?<PublicTrends backFromDetail={backFromDetail} backLabel={backLabel} catalog={catalog} client={client} route={route} navigate={navigate} current={current} watch={watch} readOnly={!!previewLogin} onAuth={()=>{loginFromEvidence.current=true;setLoginOpen(true);}} onStartTopic={topic=>{setStartTopic(topic);if(!session.authenticated)setLoginOpen(true);}}/>:route.page==='pricing'?<ServicePage instagramEnabled={current.snapshot?current.snapshot.meta.platformStatus.INSTAGRAM!=='DISABLED':undefined} client={client} roundAt={current.snapshot?.meta.roundAt} roundRevision={current.snapshot?.revision} restricted={!current.snapshot||current.snapshot.meta.restricted} onDiscover={()=>go('discover')} onWorkspace={()=>go('dashboard')} authenticated={session.authenticated}/>:route.page==='terms'||route.page==='privacy'?<LegalPage kind={route.page}/>:<main id="main-content" tabIndex={-1} className="main">{checking?<AsyncState loading/>:route.page==='not-found'?<div className="empty">페이지를 찾을 수 없습니다. <Button onClick={()=>go('discover')}>트렌드 탐색</Button></div>:<div className="empty">{session.authenticated?'작업실 정보를 확인할 수 없습니다. 다시 로그인해 주세요.':'로그인이 필요한 화면입니다.'}</div>}</main>}</div>}{protectedPage&&(workspace??<main id="main-content" tabIndex={-1} className="main">{checking?<AsyncState loading/>:<div className="empty">{session.authenticated?'작업실 정보를 확인할 수 없습니다. 다시 로그인해 주세요.':'로그인이 필요한 화면입니다.'}</div>}</main>)}
 {!protectedPage&&route.page!=='auth-done'&&<PublicFooter onNavigate={go}/>}
 {showLogin&&<LoginDialog client={client} token={token} linkKind={mailLink?.kind} consentRequired={consentRequired} previewLogin={previewLogin} onClose={close} onDone={()=>{setConsentRequired(false);setMailLink(null);setLoginOpen(false);setDismissedRoute('');if(!protectedPage&&!startTopic&&!loginFromEvidence.current)go('dashboard');loginFromEvidence.current=false;}}/>}{startTopic&&session.authenticated&&session.workspaceId&&!showLogin&&<StartProjectDialog client={client} scope={session.revision} topic={startTopic} readOnly={!!previewLogin} onClose={()=>setStartTopic(null)} onOpen={projectId=>{setStartTopic(null);navigate({page:'studio',filters:route.filters,projectId});}}/>}</>;
}
