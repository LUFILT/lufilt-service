import { Button } from '../../../shared/ui/Button';
import {useState} from 'react';
import {ApiClient} from '../../../shared/api/client';
import {useMutation} from '../../../shared/hooks/useMutation';
import {updateDisplayName} from '../api';
import type {Member} from '../memberDto';
export function ProfileForm({client,scope,member,readOnly,onLogout,onWithdraw}:{client:ApiClient;scope:number;member:Member;readOnly:boolean;onLogout:()=>void;onWithdraw:()=>void}){
 const [initial,setInitial]=useState(member.displayName);
 const [name,setName]=useState(initial),[saved,setSaved]=useState(false);
 const mutation=useMutation(client,scope);const valid=name.trim().length>0&&Array.from(name.trim()).length<=30;
 const methods=member.loginMethods;
 return <><h2>회원 정보</h2><p>내 계정과 기본 정보를 관리합니다.</p><div className="account-profile31"><span className="account-avatar31">{initial.slice(0,1)||'?'}</span><div><strong>{initial}</strong><p>{readOnly?'체험 계정':'회원 계정'}</p></div></div><form onSubmit={e=>{e.preventDefault();if(readOnly||!valid||mutation.blocked)return;void mutation.run(()=>updateDisplayName(client,name),next=>{const value=next.displayName;setInitial(value);setName(value);setSaved(true);});}}><div className="account-field31"><label htmlFor="accountName31">표시 이름</label><input id="accountName31" maxLength={30} required value={name} disabled={mutation.busy} onChange={e=>{setName(e.target.value);setSaved(false);mutation.clear();}}/><Button variant="primary" disabled={readOnly||!valid||name.trim()===initial||mutation.blocked}>{mutation.busy?'저장 중':'저장'}</Button></div>{mutation.error&&<p role="alert" className="status-banner">{mutation.error}</p>}{saved&&<p role="status">저장했습니다.</p>}{readOnly&&<p className="small muted">시연 전용 · 회원 정보 설정 미리보기</p>}</form><div className="account-field31"><label>이메일</label><span className="field-value31">{String(member.email??'—')}</span></div><div className="account-field31"><label>로그인 방식</label><span className="field-value31">{methods.map(v=>v==='EMAIL'?'이메일':v==='GOOGLE'?'Google':v).join(' · ')||'—'}</span></div><section className="account-section31"><h3>계정 관리</h3><div className="account-row31"><div><strong>로그아웃</strong><p>현재 로그인 세션을 종료합니다.</p></div><Button disabled={mutation.busy} onClick={onLogout}>로그아웃</Button></div><div className="account-row31"><div><strong>회원 탈퇴</strong><p>탈퇴하면 남은 크레딧은 소멸하고 관심 키워드, 알림, 프로젝트, 채널 정보를 지웁니다.</p></div><Button disabled={mutation.busy} onClick={onWithdraw}>탈퇴</Button></div></section></>;
}
