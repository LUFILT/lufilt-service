import {ApiClient,object,text} from '../../shared/api/client';
import {parseDisplayName} from './memberDto';
/** 신규 계약안: 운영 서버가 명시적으로 확인한 경우에만 가입 다음 단계로 진행한다. */
export async function checkEmailAvailability(c:ApiClient,email:string):Promise<boolean>{
 const response=await c.send('/auth/email-availability',{method:'POST',body:{email}});
 if(response.status!==200)throw new Error('이메일 중복 확인 응답 계약 오류');
 const data=object(await response.json());
 if(typeof data.available!=='boolean')throw new Error('이메일 중복 확인 응답 계약 오류');
 return data.available;
}
// 202는 메일 요청 접수이며 가입/인증 성공을 뜻하지 않는다.
async function accepted(c:ApiClient,path:string,body:unknown){const response=await c.send(path,{method:'POST',body});if(response.status!==202)throw new Error('인증 요청 응답 계약 오류');}
export const signup=(c:ApiClient,email:string,password:string,consent:boolean)=>accepted(c,'/auth/signup',{email,password,consent});
export const requestPasswordReset=(c:ApiClient,email:string)=>accepted(c,'/auth/password-reset',{email});
async function establishSession(c:ApiClient,path:string,body:unknown){
 const revision=c.getSession().revision;
 const response=await c.send(path,{method:'POST',body});
 if(response.status!==200)throw new Error('인증 응답 계약 오류');
 const data=object(await response.json());const member=object(data.me);const workspace=object(member.workspace);
 const token=text(data.accessToken),workspaceId=text(workspace.workspaceId);
 if(!token||!workspaceId)throw new Error('인증 응답 계약 오류');
 c.setSession(token,workspaceId,revision);return member;
}
export const login=(c:ApiClient,email:string,password:string)=>establishSession(c,'/auth/login',{email,password});
export const verifySignup=(c:ApiClient,token:string)=>establishSession(c,'/auth/signup/verify',{token});
export async function confirmPasswordReset(c:ApiClient,token:string,newPassword:string){const response=await c.send('/auth/password-reset/confirm',{method:'POST',body:{token,newPassword}});if(response.status!==204)throw new Error('비밀번호 재설정 응답 계약 오류');c.clearSession();}
export const me=(c:ApiClient,signal?:AbortSignal)=>c.json('/me',{auth:true,signal});
// 서버의 204 응답을 확인하기 전에는 탈퇴 성공으로 처리하지 않는다.
export async function withdraw(c:ApiClient){const response=await c.send('/me',{method:'DELETE',auth:true});if(response.status!==204)throw new Error('탈퇴 응답 계약 오류');}

export function validateDisplayName(value:string){const name=value.trim();if(!name||Array.from(name).length>30)throw new Error('표시 이름은 1~30자로 입력해 주세요.');return name;}
export async function updateDisplayName(client:ApiClient,value:string){
 const displayName=validateDisplayName(value);
 return parseDisplayName(await client.json('/me',{method:'PATCH',auth:true,body:{displayName}}));
}
