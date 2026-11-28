import {AsyncState} from '../../../shared/ui/AsyncState';
import {Select} from '../../../shared/ui/FormControl';
import type {useCategories} from '../hooks/useCategories';
import {categoryName} from '../categoryCatalog';

interface Props {
 catalog:ReturnType<typeof useCategories>;
 selected:string;
 onSelect:(category:string)=>void;
 onHome:()=>void;
}

export function CategorySidebar({catalog,selected,onSelect,onHome}:Props){
 const rows=catalog.data??[];
 const options=[{categoryId:'',name:'전체 분야'},...rows];
 // 서버 카탈로그 로딩 중에도 직접 링크로 선택된 분야를 잃지 않는다.
 if(selected&&!options.some(row=>row.categoryId===selected))options.push({categoryId:selected,name:categoryName(rows,selected)});
 return <aside className="trend-page-sidebar list-sidebar">
  <button type="button" className="side-return" onClick={onHome}>← 트렌드 탐색</button>
  <nav className="trend-side-content" aria-label="트렌드 분야">
   <h2 className="side-title list-sidebar-title">분야</h2>
   <div className="list-sidebar-links">{options.map(row=><button type="button" key={row.categoryId||'all'} className={`list-sidebar-link${selected===row.categoryId?' active':''}`} aria-current={selected===row.categoryId?'page':undefined} onClick={()=>onSelect(row.categoryId)}><span>{row.name}</span><span aria-hidden="true">›</span></button>)}</div>
   <div className="list-sidebar-mobile"><Select appearance="compact" aria-label="트렌드 분야 선택" value={selected} onChange={e=>onSelect(e.target.value)}>{options.map(row=><option key={row.categoryId||'all'} value={row.categoryId}>{row.name}</option>)}</Select></div>
   <AsyncState loading={catalog.status==='loading'} error={catalog.error} retryAt={catalog.retryAt} onRetry={catalog.retry}/>
  </nav>
 </aside>;
}
