export const workspacePages=['dashboard','monitor','projects','studio','credits','account'] as const;
export type WorkspacePage=typeof workspacePages[number];
export type Page='discover'|'trend-list'|'categories'|'detail'|'pricing'|'terms'|'privacy'|'auth-done'|'not-found'|WorkspacePage;
export const sortOptions=['forecast','growth','increase','videos','first_seen'] as const;
export const categoryOptions=['26','22','20','10','24','17','28','OTHER'] as const;
export const stateOptions=['EMERGING','RISING','PEAK','DECLINING'] as const;
export interface SearchFilters {q:string;category:string;period:'1d'|'7d';sort:string;state:string;discovery?:boolean}
export const defaultFilters:SearchFilters={q:'',category:'',period:'7d',sort:'forecast',state:''};
export interface Route{page:Page;filters:SearchFilters;topicId?:string;roundAt?:string;projectId?:string}
// 검색어는 탐색 화면에서만 사용한다. 상세는 돌아갈 분야·기간만 보존한다.
export function filtersForPage(page:Page,filters:SearchFilters):SearchFilters {
 if(page==='discover'||page==='trend-list')return filters;
 if(page==='categories')return {...filters,q:'',discovery:!!filters.discovery};
 if(page==='detail')return {...filters,q:''};
 return {...defaultFilters};
}
// 탐색 메뉴의 선택은 검색 결과를 좁히는 대신 일반 순위 조회로 전환한다.
export function browseFilters(filters:SearchFilters,patch:Partial<SearchFilters>):SearchFilters {
 return {...filters,...patch,q:''};
}
const isWorkspace=(p:string):p is WorkspacePage=>workspacePages.some(x=>x===p);
export function parseFilters(p:URLSearchParams):SearchFilters{
 const q=(p.get('q')??'').trim().slice(0,50),category=p.get('category')??'',sort=p.get('sort')??'',state=p.get('state')??'';
 return {q,category:(category==='OTHER'||/^[0-9]{1,4}$/.test(category))?category:'',period:p.get('period')==='1d'?'1d':'7d',sort:sortOptions.some(x=>x===sort)?sort:'forecast',state:stateOptions.some(x=>x===state)?state:'',discovery:p.get('discovery')==='true'};
}
export function parseRoute(pathname:string,search:string):Route{
 const p=new URLSearchParams(search);const filters=parseFilters(p);const path=pathname.replace(/\/$/,'')||'/';
 if(path==='/'||path==='/auth/signup/verify'||path==='/auth/password-reset'||path==='/auth/password-reset/confirm')return {page:'discover',filters};if(path==='/categories')return {page:'categories',filters:filtersForPage('categories',filters)};if(path==='/trends/list')return {page:'trend-list',filters};if(path==='/pricing')return {page:'pricing',filters:filtersForPage('pricing',filters)};if(path==='/terms')return {page:'terms',filters:filtersForPage('terms',filters)};if(path==='/privacy')return {page:'privacy',filters:filtersForPage('privacy',filters)};if(path==='/auth/done')return {page:'auth-done',filters:filtersForPage('auth-done',filters)};
 if(path.startsWith('/workspace/')){const page=path.slice(11);if(isWorkspace(page)){const id=p.get('projectId');return {page,filters:filtersForPage(page,filters),...(page==='studio'&&id&&/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id)?{projectId:id}:{})};}}
 const detail=/^\/topics\/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})$/i.exec(path);const roundAt=p.get('roundAt');
 if(detail&&roundAt&&/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d+)?\+09:00$/.test(roundAt)&&Number.isFinite(Date.parse(roundAt)))return {page:'detail',filters:filtersForPage('detail',filters),topicId:detail[1],roundAt};
 return {page:'not-found',filters:filtersForPage('not-found',filters)};
}
export function routeHref(route:Route):string{
 const p=new URLSearchParams();const f=filtersForPage(route.page,route.filters);
 for(const [key,value] of Object.entries(f)){if(value!==''&&value!==false&&value!==undefined&&!(key==='period'&&value==='7d')&&!(key==='sort'&&value==='forecast'))p.set(key,String(value));}
 let path='/';if(route.page==='detail'&&route.topicId&&route.roundAt){path='/topics/'+encodeURIComponent(route.topicId);p.set('roundAt',route.roundAt);}else if(isWorkspace(route.page)){path='/workspace/'+route.page;if(route.page==='studio'&&route.projectId)p.set('projectId',route.projectId);}else if(route.page==='trend-list')path='/trends/list';else if(route.page==='categories')path='/categories';else if(route.page==='pricing')path='/pricing';else if(route.page==='terms'||route.page==='privacy')path='/'+route.page;else if(route.page==='auth-done')path='/auth/done';
 return path+(p.size?'?'+p:'');
}
export {isWorkspace};
