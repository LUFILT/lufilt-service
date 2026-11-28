import { Input, Select } from '../../../shared/ui/FormControl';
import { Button } from '../../../shared/ui/Button';
import { categories, stateLabels } from '../../trend/api';
import type { MonitorFilters } from '../filters';

interface Props { filters: MonitorFilters; onChange: (patch: Partial<MonitorFilters>) => void }
export function WatchFilters({filters,onChange}:Props) {
    const {input,category,state,sort,limit}=filters;
    return <form className="controls23 monitor-filters" onSubmit={e => { e.preventDefault(); onChange({q:input.trim()}); }}><Input value={input} maxLength={50} aria-label="관심 키워드 검색" placeholder="관심 키워드 검색" onChange={e => onChange({input:e.target.value})}/><Button >검색</Button><Select appearance="compact" value={category} aria-label="분야" onChange={e => onChange({category:e.target.value})}><option value="">전체 분야</option>{Object.entries(categories).map(([k, v]) => <option value={k} key={k}>{v}</option>)}</Select><Select appearance="compact" value={state} aria-label="상태" onChange={e => onChange({state:e.target.value})}><option value="">전체 상태</option>{Object.entries(stateLabels).filter(([k]) => k !== 'DORMANT').map(([k, v]) => <option key={k} value={k}>{v}</option>)}</Select><Select appearance="compact" value={sort} aria-label="관심 정렬" onChange={e => onChange({sort:e.target.value})}>{[['forecast', '상승 전망순'], ['recent_change', '최근 변화순'], ['growth', '증가율순'], ['increase', '증가 건수순'], ['videos', '영상 수순'], ['saved', '저장순']].map(([k, v]) => <option value={k} key={k}>{v}</option>)}</Select><Select appearance="compact" value={limit} aria-label="표시 수" onChange={e => onChange({limit:Number(e.target.value)})}><option value="10">10개씩</option><option value="20">20개씩</option></Select></form>;
}
export function HistoryFilters({filters,onChange}:Props) {
    const {period,historyState}=filters;
    return <div className="controls23 monitor-history-filters"><div className="seg" role="group" aria-label="기록 기간">{[['7d', '7일'], ['30d', '30일'], ['all', '전체']].map(([k, v]) => <button type="button" className={period === k ? 'active' : ''} aria-pressed={period === k} key={k} onClick={() => onChange({period:k})}>{v}</button>)}</div><Select appearance="compact" value={historyState} aria-label="기록 상태" onChange={e => onChange({historyState:e.target.value})}><option value="">전체 상태</option>{Object.entries(stateLabels).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</Select></div>;
}
