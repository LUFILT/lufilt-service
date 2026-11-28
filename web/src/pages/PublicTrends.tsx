import {useCallback,useState} from 'react';
import type {ApiClient} from '../shared/api/client';
import {AsyncState} from '../shared/ui/AsyncState';
import {defaultFilters,type Route} from '../shared/routing/routes';
import type {Suggestion} from '../shared/ui/SearchSuggestions';
import {TrendPage} from '../features/trend/TrendPage';
import {DetailPage} from '../features/trend/DetailPage';
import {TrendListPage} from '../features/trend/TrendListPage';
import type {RecentTopic} from '../features/trend/components/DetailSidebar';
import type {useCategories} from '../features/trend/hooks/useCategories';
import type {useCurrentRound} from '../features/trend/hooks/useCurrentRound';
import type {WatchControl} from '../features/monitor/hooks/useWatchlist';
const emptyCatalog:import('../features/trend/categoryCatalog').Category[]=[];
export function PublicTrends({client,route,navigate,backFromDetail,backLabel,current,watch,onStartTopic,readOnly,onAuth,catalog}:{client:ApiClient;route:Route;navigate:(next:Route,replace?:boolean)=>boolean;backFromDetail:()=>void;backLabel:string;current:ReturnType<typeof useCurrentRound>;watch:WatchControl;onStartTopic:(topic:Suggestion)=>void;readOnly:boolean;onAuth:()=>void;catalog:ReturnType<typeof useCategories>}){
 const [recent,setRecent]=useState<RecentTopic[]>([]);const recordViewed=useCallback((t:RecentTopic)=>setRecent(old=>old[0]?.id===t.id&&old[0]?.name===t.name?old:[t,...old.filter(x=>x.id!==t.id)].slice(0,5)),[]);
 const studio=()=>navigate({...route,page:'studio'});
 const toList=(filters:Route['filters'])=>{if(navigate({page:filters.category&&!filters.q?'categories':'trend-list',filters})!==false)window.scrollTo(0,0);};
 const open=(topicId:string,roundAt:string)=>{
  if(route.page==='detail'&&route.topicId===topicId&&route.roundAt===roundAt)return;
  if(navigate({...route,page:'detail',topicId,roundAt})!==false){
   window.scrollTo(0,0);
  }
 };
 // Keep discovery shell mounted even before the first public-round response.
 if(route.page==='detail'&&route.topicId&&route.roundAt){const {topicId}=route;const snapshot=current.snapshot;return snapshot?<DetailPage backLabel={backLabel} recent={recent} onViewed={recordViewed} client={client} topicId={route.topicId} roundAt={route.roundAt} meta={snapshot.meta} revision={snapshot.revision} onBack={backFromDetail} onStudio={onStartTopic} onOpen={id=>open(id,snapshot.meta.roundAt)} onSave={()=>watch.toggle(topicId)} readOnly={readOnly} onAuth={onAuth} saved={watch.ids.includes(route.topicId)} saveDisabled={!watch.ready||watch.busy||watch.readOnly}/>:<main id="main-content" tabIndex={-1} className="main"><AsyncState loading={!current.error} error={current.error} retryAt={current.until} onRetry={current.retry}/></main>;}
 if(route.page==='trend-list'||route.page==='categories')return <TrendListPage client={client} filters={route.filters} catalog={catalog} snapshot={current.snapshot} roundError={current.error} retryRound={current.retry} watch={watch} categoryMode={route.page==='categories'} onFilter={filters=>navigate({page:route.page,filters})} onOpen={open} onHome={()=>navigate({page:'discover',filters:{...defaultFilters}})}/>;
 if(catalog.data?.length===0)return <main id="main-content" tabIndex={-1} className="main"><div className="empty">등록된 분야가 없습니다.</div></main>;
 if(catalog.error)return <main id="main-content" tabIndex={-1} className="main"><AsyncState error={catalog.error} retryAt={catalog.retryAt} onRetry={catalog.retry}/></main>;
 return <TrendPage catalog={catalog.data??emptyCatalog} onList={toList} readOnly={readOnly} client={client} filters={route.filters} snapshot={current.snapshot} roundError={current.error} roundRetryAt={current.until} retryRound={current.retry} onFilter={filters=>navigate({page:'discover',filters})} onOpen={open} onStudio={studio} watch={watch}/>;
}
