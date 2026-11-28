import type {ApiClient} from '../shared/api/client';
import type {Page, Route, WorkspacePage} from '../shared/routing/routes';
import type {RoundSnapshot} from '../features/trend/TrendPage';
import type {WatchControl} from '../features/monitor/hooks/useWatchlist';
import type {ScreenNotifications} from '../features/monitor/hooks/useScreenNotifications';
import type {MonitorFilters} from '../features/monitor/filters';
import {Dashboard} from '../features/workspace/components/Dashboard';
import {MonitorPage} from '../features/monitor/components/MonitorPage';
import {ProjectsPage} from '../features/projects/components/ProjectsPage';
import {StudioPage} from '../features/studio/components/StudioPage';
import {CreditsPage} from '../features/billing/components/CreditsPage';
import {AccountPage} from '../features/auth/components/AccountPage';

type MonitorTab = 'watch'|'history'|'notifications';
interface WorkspaceRouteProps {
    page: WorkspacePage; client: ApiClient; scope: number; readOnly: boolean;
    snapshot: RoundSnapshot|null; projectId?: string; watch: WatchControl;
    notifications: ScreenNotifications; monitorTab: MonitorTab; monitorFilters: MonitorFilters;
    onMonitorTab: (tab: MonitorTab) => void; onMonitorFilters: (patch: Partial<MonitorFilters>) => void;
    go: (page: Page) => boolean; navigate: (route: Route) => boolean; filters: Route['filters'];
    onDirty: (dirty: boolean) => void; onLogout: () => void;
}
export function WorkspaceRoute({page,client,scope,readOnly,snapshot,projectId,watch,notifications,monitorTab,monitorFilters,onMonitorTab,onMonitorFilters,go,navigate,filters,onDirty,onLogout}:WorkspaceRouteProps){
    const props={client,scope};
    const restricted=!snapshot||snapshot.meta.restricted;
    const roundRevision=snapshot?.revision;
    const openTopic=(topicId:string,roundAt:string)=>navigate({page:'detail',filters,topicId,roundAt});
    const openProject=(projectId:string)=>navigate({page:'studio',filters,projectId});
    const openMonitor=(tab:MonitorTab)=>{onMonitorTab(tab);go('monitor');};
    switch(page){
        case 'dashboard': return <Dashboard {...props} roundRevision={roundRevision} restricted={restricted} readOnly={readOnly} watch={watch} onProjects={()=>go('projects')} onMonitor={()=>openMonitor('watch')} onHistory={()=>openMonitor('history')} onOpen={openTopic} onProject={openProject}/>;
        case 'monitor': return <MonitorPage {...props} filters={monitorFilters} onFiltersChange={onMonitorFilters} notifications={notifications} initialTab={monitorTab} onTabChange={onMonitorTab} roundRevision={roundRevision} restricted={restricted} watch={watch} onOpen={openTopic}/>;
        case 'projects': return <ProjectsPage {...props} readOnly={readOnly} onOpen={openProject}/>;
        case 'studio': return <StudioPage key={projectId??'studio'} {...props} onProjects={()=>go('projects')} onDirty={onDirty} readOnly={readOnly} initialProjectId={projectId} roundMeta={snapshot?.meta} roundRevision={roundRevision}/>;
        case 'credits': return <CreditsPage {...props}/>;
        case 'account': return <AccountPage {...props} readOnly={readOnly} onLogout={onLogout} onCredits={()=>go('credits')} onMonitor={()=>go('monitor')} onWithdrawn={onLogout}/>;
    }
}
