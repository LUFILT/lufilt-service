import { Button } from '../../../shared/ui/Button';
import {useCallback} from 'react';
import {ApiClient} from '../../../shared/api/client';
import {useResource} from '../../../shared/hooks/useResource';
import {ResourcePanel} from '../../../shared/ui/ResourcePanel';
import {series} from '../analysis';
import type {TrendItem} from '../api';
import {format,Spark} from './TrendVisuals';
export function ComparePanel({client,items,roundAt,revision,onClose}:{client:ApiClient;items:TrendItem[];roundAt:string;revision:number;onClose:()=>void}){
 const key=items.map(x=>x.topicId).join(',');const load=useCallback(async(signal:AbortSignal)=>Promise.all(key.split(',').filter(Boolean).map(id=>series(client,id,'7d',false,signal))),[client,key]);const r=useResource(JSON.stringify([key,roundAt,revision]),load,!!key);
 return <section className="compare-panel"><div className="section-bar"><div><h2>키워드 비교</h2><p>최근 7일 · YouTube 광고 표시 없는 영상 수 기준</p></div><Button onClick={onClose}>비교 닫기</Button></div><ResourcePanel resource={r}>{data=><div className="compare-grid">{items.map((item,i)=><article className="compare-cell" key={item.topicId}><h3>{item.name}</h3><p className="small muted">7일 광고 표시 없는 영상</p><strong>{format(data[i]?.summary.YOUTUBE?.count??null,'건')}</strong><p>{format(data[i]?.summary.YOUTUBE?.growthPct??null,'%')} · 직전 기간 대비</p><Spark values={data[i]?.youtube.map(x=>x?.n??null)??[]}/><p className="small muted">7일 상승 점수 {format(item.forecastScore,'점')}</p></article>)}</div>}</ResourcePanel><p className="small muted">NAVER 상대 검색 지수는 키워드 간 비교 대상에서 제외합니다.</p></section>;
}
