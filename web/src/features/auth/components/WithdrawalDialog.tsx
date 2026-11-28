import { Button } from '../../../shared/ui/Button';
import {useCallback,useRef,useState} from 'react';
import {ApiClient} from '../../../shared/api/client';
import {describeError} from '../../../shared/api/errors';
import {useResource} from '../../../shared/hooks/useResource';
import {Modal} from '../../../shared/ui/Modal';
import {ResourcePanel} from '../../../shared/ui/ResourcePanel';
import {refundableOrders} from '../../billing/withdrawal';
import {withdraw} from '../api';
import {WithdrawalPolicy} from './WithdrawalPolicy';
export function WithdrawalDialog({client,scope,onClose,onWithdrawn,readOnly=false}:{client:ApiClient;scope:number;onClose:()=>void;onWithdrawn:()=>void;readOnly?:boolean}){
 const load=useCallback((signal:AbortSignal)=>refundableOrders(client,signal),[client]);const orders=useResource(`withdraw:${scope}`,load);
 const [ack,setAck]=useState(false),[busy,setBusy]=useState(false),[error,setError]=useState('');const locked=useRef(false);
 const submit=async()=>{if(readOnly||locked.current||!ack||orders.status!=='success'||client.getSession().revision!==scope)return;locked.current=true;setBusy(true);setError('');try{await withdraw(client);onWithdrawn();}catch(e){setError(describeError(e));setAck(false);orders.retry();}finally{locked.current=false;setBusy(false);}};
 return <Modal title="회원 탈퇴" onClose={onClose} busy={busy}><p>탈퇴하기 전에 아래 내용을 확인해 주십시오.</p><div className="account-row31"><div><strong>환불할 수 있는 결제</strong><ResourcePanel resource={orders}>{items=>items.length?<><p>탈퇴 전에 환불을 요청할 수 있는 주문입니다. 현재 프론트엔드의 환불 요청 기능은 아직 연결되지 않았습니다.</p><ul>{items.map(o=><li key={o.orderId}>{o.productName} · {o.amountKrw.toLocaleString('ko-KR')}원 / {o.credits}크레딧</li>)}</ul></>:<p>없음</p>}</ResourcePanel></div></div><WithdrawalPolicy/>{readOnly&&<p className="account-note31">시연 전용 · 회원 탈퇴 절차 미리보기</p>}<label><input type="checkbox" checked={ack} disabled={readOnly||busy||orders.status!=='success'} onChange={e=>setAck(e.target.checked)}/> 위 내용을 확인했으며 회원 탈퇴에 동의합니다.</label>{error&&<p className="field-err" role="alert">{error}</p>}<div className="modal-actions"><Button disabled={busy} onClick={onClose}>취소</Button><Button variant="primary" disabled={readOnly||!ack||busy||orders.status!=='success'} onClick={()=>void submit()}>{busy?'탈퇴 처리 중':'탈퇴하기'}</Button></div></Modal>;
}
