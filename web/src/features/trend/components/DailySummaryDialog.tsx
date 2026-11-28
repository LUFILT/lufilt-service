import { Button } from '../../../shared/ui/Button';
import type {Series,Platform} from '../analysis';
import {Modal} from '../../../shared/ui/Modal';
export function DailySummaryDialog({day,platform,data,onClose,onEvidence}:{day:string;platform:Platform;data:Series;onClose:()=>void;onEvidence:()=>void}){
 const i=data.days.indexOf(day);const value=platform==='NAVER'?data.naver[i]:platform==='YOUTUBE'?data.youtube[i]:data.instagram[i];
 const rows: [string,string][] = value==null?[['수집 상태','미수집']]:typeof value==='number'?[['NAVER 상대 검색 지수',String(value)]]:[['전체 콘텐츠',(value.n+value.a+value.u)+'건'],['광고 표시 없음',value.n+'건'],['광고 표시',value.a+'건'],['확인 불가',value.u+'건']];
 return <Modal title={`${day} · 일별 집계`} onClose={onClose}><p className="small muted">{platform} · 수집된 데이터 기준</p><div className="day-summary36">{rows.map(([k,v])=><div key={k}><span>{k}</span><strong>{v}</strong></div>)}</div><p className="small muted">{platform==='NAVER'?'동일 키워드의 기간 내 상대값입니다.':value==null?'데이터 수집 상태를 확인할 수 있습니다.':'광고 표시 확인 상태별로 집계합니다.'}</p><div className="modal-actions"><Button onClick={onClose}>닫기</Button>{platform!=='NAVER'&&value!=null&&<Button variant="primary" onClick={()=>{onEvidence();onClose();}}>해당일 근거 보기</Button>}</div></Modal>;
}
